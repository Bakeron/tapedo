package io.github.bakeron.tapedo.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import io.github.bakeron.tapedo.security.DatabasePassphrase
import io.github.bakeron.tapedo.security.KeyLostException
import java.io.File
import java.io.IOException
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(entities = [NoteEntity::class], version = 1, exportSchema = true)
abstract class TapedoDatabase : RoomDatabase() {
    abstract fun notes(): NoteDao

    /**
     * Where the database and its passphrase live. Only tests pass their own names,
     * so an instrumented test never opens, sets aside or deletes the real notes.
     */
    data class Files(
        val database: String = "tapedo.db",
        val passphrase: String = DatabasePassphrase.FILE_NAME,
        val keyAlias: String = DatabasePassphrase.KEY_ALIAS,
    ) {
        /** "tapedo" for "tapedo.db" - set-aside files and the notice are named after it. */
        val base: String get() = database.removeSuffix(".db")

        /** Left next to the database when old files were set aside; the home screen explains it once. */
        val lockedNotice: String get() = "$base-locked-notice"
    }

    companion object {
        private val SQLITE_SIDE_FILES = listOf("", "-wal", "-shm", "-journal")

        /**
         * Opens the database encrypted with SQLCipher (AES-256); the whole file is unreadable without the key.
         * Does disk and Keystore work - call it off the main thread.
         * A temporary Keystore / disk error is thrown as is and changes nothing; the next call tries again.
         */
        fun open(context: Context, files: Files = Files()): TapedoDatabase {
            System.loadLibrary("sqlcipher")
            val dbFile = context.getDatabasePath(files.database)
            val passphrase = try {
                DatabasePassphrase.get(context, mayCreate = !dbFile.exists(), files.passphrase, files.keyAlias)
            } catch (e: KeyLostException) {
                // Android lost the key: these notes can never be decrypted, by anyone. Keep the files
                // (renamed, never deleted) and start an empty database instead of crashing on every launch.
                setAside(context, dbFile, files)
                DatabasePassphrase.get(context, mayCreate = true, files.passphrase, files.keyAlias)
            }
            // Raw-key form x'<64 hex>': the key is already random, so SQLCipher skips its slow
            // password stretching (PBKDF2, 256 000 rounds) on every launch.
            val rawKey = "x'".toByteArray(Charsets.US_ASCII) + passphrase + "'".toByteArray(Charsets.US_ASCII)
            passphrase.fill(0)
            // SQLCipher keeps rawKey in memory for as long as the database is open (it reopens connections with it),
            // so it cannot be wiped here - only the passphrase copy above is.
            val factory = SupportOpenHelperFactory(rawKey)
            return Room.databaseBuilder(context, TapedoDatabase::class.java, files.database)
                .openHelperFactory(factory)
                .build()
        }

        /** Renames the database files to "tapedo-locked-<time>.db*" (the home screen tells the user once). */
        private fun setAside(context: Context, dbFile: File, files: Files) {
            val suffix = "locked-${System.currentTimeMillis()}"
            // The notice comes first: made after the renames and failing, the next start would quietly open
            // a fresh database and the user would never hear about the notes set aside.
            val notice = File(dbFile.parentFile, files.lockedNotice)
            notice.createNewFile()
            var renamed = false
            for (side in SQLITE_SIDE_FILES) {
                val f = File(dbFile.path + side)
                if (!f.exists()) continue
                if (!f.renameTo(File(dbFile.parentFile, "${files.base}-$suffix.db$side"))) {
                    if (!renamed) notice.delete() // nothing was set aside yet
                    // Opening a new database over the old file would fail anyway - better to retry later.
                    throw IOException("Could not set aside ${f.name}")
                }
                renamed = true
            }
            DatabasePassphrase.setAside(context, suffix, files.passphrase)
        }

        /** True when notes were set aside after a lost key and the user has not been told yet. */
        fun lockedNoticePending(context: Context, files: Files = Files()): Boolean =
            File(context.getDatabasePath(files.database).parentFile, files.lockedNotice).exists()

        fun dismissLockedNotice(context: Context, files: Files = Files()) {
            File(context.getDatabasePath(files.database).parentFile, files.lockedNotice).delete()
        }
    }
}
