package io.github.bakeron.tapedo.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The backup file the user picked in the system file picker (a phone folder, Google Drive...). Swappable in tests. */
interface BackupFiles {
    suspend fun read(uri: String): ByteArray

    suspend fun write(uri: String, bytes: ByteArray)

    /**
     * Removes a file the picker made for a backup that then failed; best effort, never throws.
     * Only an empty file: an older backup picked again in the picker is never removed by a failed save.
     */
    suspend fun delete(uri: String)
}

class ContentBackupFiles(context: Context) : BackupFiles {
    private val resolver = context.applicationContext.contentResolver

    override suspend fun read(uri: String): ByteArray = withContext(Dispatchers.IO) {
        resolver.openInputStream(Uri.parse(uri))?.use { input ->
            // A wrong pick (a film) must not fill the memory; thousands of cards are well under this.
            // (InputStream.readNBytes needs Android 13.)
            val out = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(chunk)
                if (n < 0) break
                out.write(chunk, 0, n)
                if (out.size() > MAX_BYTES) throw IOException("File too big for a backup")
            }
            out.toByteArray()
        } ?: throw IOException("Cannot open the file")
    }

    override suspend fun write(uri: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        // "wt": an older file picked again is cut to the new length, not left with its old tail.
        val out = resolver.openOutputStream(Uri.parse(uri), "wt") ?: throw IOException("Cannot open the file")
        out.use { it.write(bytes) }
    }

    override suspend fun delete(uri: String) = withContext(Dispatchers.IO) {
        try {
            val empty = resolver.openInputStream(Uri.parse(uri))?.use { it.read() == -1 } ?: false
            if (empty) DocumentsContract.deleteDocument(resolver, Uri.parse(uri))
        } catch (e: Exception) {
            // Some places (an app's own picker) do not allow deleting - the empty file stays, the message still says.
        }
        Unit
    }

    private companion object {
        const val MAX_BYTES = 32 * 1024 * 1024
    }
}
