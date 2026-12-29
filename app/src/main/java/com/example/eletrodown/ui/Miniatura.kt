package com.example.eletrodown.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Capa embutida (música) ou um quadro do vídeo. */
private fun extrairImagem(arquivo: File): Bitmap? = runCatching {
    val leitor = MediaMetadataRetriever()
    try {
        leitor.setDataSource(arquivo.absolutePath)
        val original = leitor.embeddedPicture?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
            ?: leitor.getFrameAtTime(1_000_000L)
        // Reduz para não pesar na memória
        original?.let {
            Bitmap.createScaledBitmap(it, 252, (252 * it.height / it.width).coerceAtLeast(1), true)
        }
    } finally {
        leitor.release()
    }
}.getOrNull()

@Composable
fun Miniatura(url: String?, arquivo: File, modifier: Modifier) {
    // No MP3 a capa gravada no arquivo vale mais que a miniatura do YouTube
    val mp3 = arquivo.extension.equals("mp3", true)
    val imagem by produceState<Any?>(initialValue = null, url, arquivo.absolutePath, arquivo.lastModified()) {
        val web = url?.ifBlank { null }
        value = if (mp3) withContext(Dispatchers.IO) { extrairImagem(arquivo) } ?: web
        else web ?: withContext(Dispatchers.IO) { extrairImagem(arquivo) }
    }
    Box(modifier) {
        imagem?.let {
            AsyncImage(
                model = it,
                contentDescription = arquivo.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
        }
    }
}
