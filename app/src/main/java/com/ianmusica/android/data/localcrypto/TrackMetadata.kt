package com.ianmusica.android.data.localcrypto
import android.media.MediaMetadataRetriever
import java.io.File
internal data class MediaTags(val title:String,val artist:String,val album:String,val albumUrl:String)
/** Reads labels only after the decoded output passed validation. Failure simply keeps embedded identity. */
internal object TrackMetadata {
    fun read(file:File, fallbackTitle:String):MediaTags {
        val retriever=MediaMetadataRetriever()
        return try{ retriever.setDataSource(file.absolutePath);MediaTags(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty().trim().ifBlank{fallbackTitle},retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty().trim(),retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty().trim(),"") } finally {runCatching{retriever.release()}}
    }
}
