package io.github.bakeron.tapedo.core.backup

import io.github.bakeron.tapedo.core.data.NoteRepository
import io.github.bakeron.tapedo.core.model.ChecklistItem
import io.github.bakeron.tapedo.core.model.Note
import io.github.bakeron.tapedo.core.model.NoteType
import io.github.bakeron.tapedo.core.model.Priority
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.time.LocalDate
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Why a backup file could not be read. */
enum class BackupProblem {
    /** Not a Tapedo backup at all (another file was picked). */
    NOT_A_BACKUP,

    /** Made by a newer Tapedo - this one cannot read it. */
    NEWER_VERSION,

    /** The password does not open it - or the file was damaged; AES-GCM cannot tell the two apart. */
    WRONG_PASSWORD,
}

class BackupException(val problem: BackupProblem) : Exception(problem.name)

/**
 * A backup file of all cards, encrypted with a password the user makes up - the only copy of the notes that
 * survives uninstalling Tapedo (the database key lives in the phone's Keystore and is gone with the app).
 *
 * File: "TAPEDOBK", format version (1 byte), PBKDF2 rounds (4 bytes), salt (16), IV (12), then the cards as
 * JSON in AES-256-GCM. The header is authenticated too, so a changed round count fails like a wrong password.
 * Plain JVM crypto - the same file opens on any phone, and in the unit tests.
 */
object NoteBackup {
    const val VERSION: Byte = 1

    /** PBKDF2-HMAC-SHA256 rounds (OWASP 2023): a guessed password costs about a second on a phone, every guess. */
    const val ROUNDS = 600_000

    /** The extension the file picker suggests. */
    const val EXTENSION = "tapedo"

    private val MAGIC = "TAPEDOBK".toByteArray(Charsets.US_ASCII)
    private const val SALT_SIZE = 16
    private const val IV_SIZE = 12
    private const val TAG_BITS = 128
    private val HEADER_SIZE = MAGIC.size + 1 + 4 + SALT_SIZE + IV_SIZE

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    fun write(notes: List<Note>, password: CharArray, createdAtMillis: Long, rounds: Int = ROUNDS): ByteArray {
        val random = SecureRandom()
        val salt = ByteArray(SALT_SIZE).also(random::nextBytes)
        val iv = ByteArray(IV_SIZE).also(random::nextBytes)
        val header = ByteBuffer.allocate(HEADER_SIZE).put(MAGIC).put(VERSION).putInt(rounds).put(salt).put(iv).array()
        val plain = json.encodeToString(BackupFile.serializer(), BackupFile(createdAtMillis, notes.map(::BackupNote)))
            .toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(password, salt, rounds), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(header)
        return header + cipher.doFinal(plain)
    }

    /** The cards in the file, without ids. @throws BackupException */
    fun read(file: ByteArray, password: CharArray): List<Note> {
        if (file.size < HEADER_SIZE || !file.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) {
            throw BackupException(BackupProblem.NOT_A_BACKUP)
        }
        val buffer = ByteBuffer.wrap(file, MAGIC.size, HEADER_SIZE - MAGIC.size)
        // Unsigned: a byte of 128+ read as negative would pass as an old version.
        if ((buffer.get().toInt() and 0xFF) > VERSION) throw BackupException(BackupProblem.NEWER_VERSION)
        val rounds = buffer.getInt()
        // A damaged header must not make the phone hash for minutes (or crash on a negative count).
        if (rounds !in 1..ROUNDS * 10) throw BackupException(BackupProblem.WRONG_PASSWORD)
        val salt = ByteArray(SALT_SIZE).also { buffer.get(it) }
        val iv = ByteArray(IV_SIZE).also { buffer.get(it) }
        val plain = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(password, salt, rounds), GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(file, 0, HEADER_SIZE)
            cipher.doFinal(file, HEADER_SIZE, file.size - HEADER_SIZE)
        } catch (e: AEADBadTagException) {
            throw BackupException(BackupProblem.WRONG_PASSWORD)
        } catch (e: GeneralSecurityException) {
            throw BackupException(BackupProblem.WRONG_PASSWORD)
        }
        val backup = try {
            json.decodeFromString(BackupFile.serializer(), plain.toString(Charsets.UTF_8))
        } catch (e: SerializationException) {
            throw BackupException(BackupProblem.NOT_A_BACKUP)
        } catch (e: IllegalArgumentException) {
            throw BackupException(BackupProblem.NOT_A_BACKUP)
        }
        return backup.notes.map { it.toNote() }
    }

    private fun key(password: CharArray, salt: ByteArray, rounds: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, rounds, 256)
        try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES").also { bytes.fill(0) }
        } finally {
            spec.clearPassword()
        }
    }
}

/** What restoring did: cards added, and cards skipped because Tapedo already has the very same card. */
data class Restored(val added: Int, val alreadyThere: Int)

/** Saving and restoring all cards; the file itself is read and written by the app (the system file picker). */
class NotesBackup(
    private val notes: NoteRepository,
    private val rounds: Int = NoteBackup.ROUNDS,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** The file's bytes and how many cards are in it. */
    suspend fun export(password: CharArray): Pair<ByteArray, Int> {
        val all = notes.observeAll().first()
        return withContext(Dispatchers.Default) { NoteBackup.write(all, password, now(), rounds) } to all.size
    }

    /**
     * Adds the file's cards; a card that is already here (same content) is skipped, so restoring twice
     * changes nothing. Nothing in Tapedo is replaced or deleted. @throws BackupException
     */
    suspend fun restore(file: ByteArray, password: CharArray): Restored {
        val fromFile = withContext(Dispatchers.Default) { NoteBackup.read(file, password) }
        val here = notes.observeAll().first().map { it.copy(id = 0) }.toMutableSet()
        var added = 0
        // Oldest first, so cards of the same moment keep their order in the box.
        for (note in fromFile.sortedBy { it.createdAtMillis }) {
            val card = note.copy(id = 0)
            if (!here.add(card)) continue
            notes.save(card)
            added++
        }
        return Restored(added, fromFile.size - added)
    }
}

@Serializable
private class BackupFile(val createdAtMillis: Long, val notes: List<BackupNote>, val version: Int = 1)

/** The file's own card format - kept apart from [Note], so a later model change cannot break old files. */
@Serializable
private class BackupNote(
    val title: String = "",
    val body: String = "",
    val type: String = NoteType.NOTE.name,
    val priority: String = Priority.MEDIUM.name,
    val items: List<ChecklistItem> = emptyList(),
    val dueEpochDay: Long? = null,
    val timeMinutes: Int? = null,
    val place: String? = null,
    val done: Boolean = false,
    val byAi: Boolean = false,
    val createdAtMillis: Long = 0,
) {
    constructor(n: Note) : this(
        n.title, n.body, n.type.name, n.priority.name, n.items, n.dueEpochDay, n.timeMinutes, n.place, n.done, n.byAi, n.createdAtMillis,
    )

    fun toNote() = Note(
        title = title,
        body = body,
        type = NoteType.entries.firstOrNull { it.name == type } ?: NoteType.NOTE,
        priority = Priority.entries.firstOrNull { it.name == priority } ?: Priority.MEDIUM,
        items = items,
        // An edited or foreign file may hold any number; a day out of the calendar's range would crash drawing the card.
        dueEpochDay = dueEpochDay?.takeIf { it in DAYS },
        timeMinutes = timeMinutes?.takeIf { it in 0 until 24 * 60 },
        place = place,
        done = done,
        byAi = byAi,
        createdAtMillis = createdAtMillis,
    )
}

/** Days a card may be due on - years 1 to 9999, well inside what the date code can draw. */
private val DAYS = LocalDate.of(1, 1, 1).toEpochDay()..LocalDate.of(9999, 12, 31).toEpochDay()
