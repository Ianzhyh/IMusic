package com.ianmusica.android.data.localcrypto

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.*
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

class LocalSource(val token: String, val name: String, val tree: Boolean)
class DocumentEntry(val id: String, val name: String, val size: Long, val modified: Long, val uri: Uri)

@Singleton
class LocalSourceStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val prefs get() = context.getSharedPreferences("encrypted_local_sources", Context.MODE_PRIVATE)
    private fun digest(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it.toInt() and 255) }.take(32)
    private fun readList(): List<LocalSource> {
        val raw = prefs.getString("sources", "") ?: return emptyList()
        return raw.split('|').mapNotNull { line ->
            val parts = line.split('\t'); if (parts.size < 3) return@mapNotNull null
            runCatching { LocalSource(parts[0], parts[1], parts[2] == "1") }.getOrNull()
        }
    }
    fun remember(source: LocalSource, uri: Uri) { prefs.edit().putString("uri:" + source.token, uri.toString()).commit() }
    fun list(): List<LocalSource> = readList()
    fun uriOf(token: String): Uri? {
        val stored = prefs.getString("uri:" + token, null); if (stored != null) return Uri.parse(stored)
        return if (token.startsWith("private:")) Uri.fromFile(File(context.filesDir, "decrypted-audio/" + token.removePrefix("private:"))) else null
    }
    /** Read-only MediaStore-discovered encrypted files. The URI grant is READ_MEDIA_AUDIO, no SAF copy or write is needed. */
    fun mediaStoreEncryptedEntries(): List<DocumentEntry> {
        val collection=android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection=arrayOf(android.provider.MediaStore.Audio.Media._ID,android.provider.MediaStore.Audio.Media.DISPLAY_NAME,android.provider.MediaStore.Audio.Media.SIZE,android.provider.MediaStore.Audio.Media.DATE_MODIFIED)
        val result=ArrayList<DocumentEntry>()
        runCatching {
            context.contentResolver.query(collection,projection,null,null,null)?.use { c ->
                while(c.moveToNext() && result.size<4000){
                    val name=c.getString(1).orEmpty(); val fmt=QmcFormat.fromName(name) ?: continue
                    val id=c.getLong(0); val size=c.getLong(2); val modified=c.getLong(3)
                    if(size<=0L||size>MAX_DECODED_BYTES)continue
                    val uri=android.content.ContentUris.withAppendedId(collection,id)
                    result.add(DocumentEntry(uri.toString(),name,size,modified,uri))
                }
            }
        }
        return result
    }
    fun entries(source: LocalSource): List<DocumentEntry> {
        val u = uriOf(source.token) ?: throw SecurityException("来源授权已失效，请重新选择文件夹")
        if (!source.tree) return listOf(DocumentEntry(u.toString(), source.name, 0, 0, u))
        val result = ArrayList<DocumentEntry>(); val queue = ArrayDeque<Pair<String, Int>>(); queue.add(DocumentsContract.getTreeDocumentId(u) to 0)
        val cols = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED)
        while (queue.isNotEmpty() && result.size < 4000) {
            val (dir, depth) = queue.removeFirst(); val children = DocumentsContract.buildChildDocumentsUriUsingTree(u, dir)
            val cursor = context.contentResolver.query(children, cols, null, null, null) ?: continue
            cursor.use { c -> while (c.moveToNext() && result.size < 4000) {
                if (c.isNull(0)) continue; val id = c.getString(0) ?: continue; val name = c.getString(1).orEmpty(); val mime = c.getString(2).orEmpty()
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) { if (depth < 10) queue.add(id to depth + 1); continue }
                val size = if (c.isNull(3)) 0L else c.getLong(3); val modified = if (c.isNull(4)) 0L else c.getLong(4)
                result.add(DocumentEntry(id, name, size, modified, DocumentsContract.buildDocumentUriUsingTree(u, id)))
            } }
        }; return result
    }
    fun idFor(source: LocalSource, entry: DocumentEntry) = digest(source.token + "\u0000" + entry.id + "\u0000" + entry.size + "\u0000" + entry.modified).take(32)
}

class InputFileSource(private val fd: ParcelFileDescriptor, override val size: Long) : QmcSource, AutoCloseable {
    private val input = FileInputStream(fd.fileDescriptor); private val lock = Any()
    override fun read(offset: Long, target: ByteArray, count: Int): Int = synchronized(lock) { if (offset < 0 || count < 0) return 0; if (input.channel.position() != offset) input.channel.position(offset); input.read(target, 0, count) }
    override fun close() { runCatching { input.close() }; runCatching { fd.close() } }
}
class RandomAccessSource(file: File) : QmcSource, AutoCloseable {
    private val io = RandomAccessFile(file, "r"); override val size: Long = io.length()
    override fun read(offset: Long, target: ByteArray, count: Int): Int { if (offset < 0) return 0; synchronized(this) { io.seek(offset); return io.read(target, 0, count) } }
    override fun close() { io.close() }
}

internal fun openAndroidSource(resolver: ContentResolver, url: String, size: Long): QmcSource {
    val u = Uri.parse(url)
    if (u.scheme == "file") return RandomAccessSource(File(u.path ?: throw FileNotFoundException("source path missing")))
    val fd = resolver.openFileDescriptor(u, "r") ?: throw FileNotFoundException("内容提供方无法打开授权文件")
    return InputFileSource(fd, size)
}
