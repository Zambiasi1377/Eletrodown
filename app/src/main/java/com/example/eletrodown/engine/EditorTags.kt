package com.example.eletrodown.engine

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.example.eletrodown.data.InfoFaixa
import com.mpatric.mp3agic.ID3v23Tag
import com.mpatric.mp3agic.Mp3File
import java.io.File

/** Grava informações e capa no MP3 e renomeia para "Artista - Título.mp3". */
object EditorTags {

    /** Cria uma cópia temporária já com as informações novas. */
    fun preparar(context: Context, original: File, info: InfoFaixa, capa: ByteArray?): File {
        val mp3 = Mp3File(original.absolutePath)
        val antiga = if (mp3.hasId3v2Tag()) mp3.id3v2Tag else null
        val tag = ID3v23Tag()
        tag.artist = info.artista
        tag.title = info.titulo
        tag.album = info.album
        if (info.ano.isNotBlank()) tag.year = info.ano
        // Sem capa nova, mantém a que já existe
        val imagem = capa ?: antiga?.albumImage
        if (imagem != null) {
            val tipo = if (capa != null) "image/jpeg" else antiga?.albumImageMimeType ?: "image/jpeg"
            tag.setAlbumImage(imagem, tipo)
        }
        mp3.removeId3v1Tag()
        mp3.id3v2Tag = tag
        val temp = File(context.cacheDir, "tags_temp.mp3")
        temp.delete()
        mp3.save(temp.absolutePath)
        return temp
    }

    fun uriDe(context: Context, arquivo: File): Uri? {
        val colecao = MediaStore.Audio.Media.getContentUri("external")
        return context.contentResolver.query(
            colecao,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.DATA}=?",
            arrayOf(arquivo.absolutePath),
            null
        )?.use { c -> if (c.moveToFirst()) Uri.withAppendedPath(colecao, c.getLong(0).toString()) else null }
    }

    private fun nomeNovo(original: File, info: InfoFaixa): String {
        val base = "${info.artista} - ${info.titulo}"
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
            .take(100)
        var nome = "$base.mp3"
        var n = 2
        while (nome != original.name && File(original.parentFile, nome).exists()) {
            nome = "$base ($n).mp3"
            n++
        }
        return nome
    }

    /** Substitui o conteúdo do original. Lança SecurityException se o Android exigir permissão. */
    fun gravar(context: Context, original: File, temp: File, info: InfoFaixa) {
        val nome = nomeNovo(original, info)
        val uri = if (Build.VERSION.SDK_INT >= 29) uriDe(context, original) else null
        if (uri != null) {
            val saida = context.contentResolver.openOutputStream(uri, "wt")
                ?: error("Não foi possível gravar o arquivo")
            saida.use { out -> temp.inputStream().use { it.copyTo(out) } }
            if (nome != original.name) {
                val valores = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, nome) }
                context.contentResolver.update(uri, valores, null, null)
            }
        } else {
            original.outputStream().use { out -> temp.inputStream().use { it.copyTo(out) } }
            if (nome != original.name) original.renameTo(File(original.parentFile, nome))
        }
        temp.delete()
    }
}
