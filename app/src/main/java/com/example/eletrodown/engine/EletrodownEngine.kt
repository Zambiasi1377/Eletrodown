package com.example.eletrodown.engine

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.eletrodown.data.InfoMidia
import com.example.eletrodown.data.ItemPlaylist
import com.example.eletrodown.data.OpcaoDownload
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONObject
import java.io.File
import java.util.Locale

object EletrodownEngine {

    fun buscarInfo(url: String): InfoMidia {
        val isPlaylist = url.contains("list=", ignoreCase = true) ||
            url.contains("/playlist", ignoreCase = true)

        val request = YoutubeDLRequest(url)
        request.addOption("--no-warnings")
        request.addOption("-J")
        if (isPlaylist) {
            request.addOption("--flat-playlist")
            request.addOption("--yes-playlist")
        } else {
            request.addOption("--no-playlist")
        }

        val resposta = YoutubeDL.getInstance().execute(request)
        val json = JSONObject(resposta.out)
        val entries = json.optJSONArray("entries")

        if (entries != null && entries.length() > 0) {
            val lista = mutableListOf<ItemPlaylist>()
            var duracaoTotal = 0L
            for (i in 0 until entries.length()) {
                val e = entries.optJSONObject(i) ?: continue
                val dur = if (e.has("duration") && !e.isNull("duration")) e.optLong("duration") else null
                if (dur != null) duracaoTotal += dur
                val idVideo = e.optString("id")
                val thumb = e.optString("thumbnail").ifBlank {
                    if (idVideo.isNotBlank()) "https://i.ytimg.com/vi/$idVideo/hqdefault.jpg" else ""
                }.ifBlank { null }

                lista.add(
                    ItemPlaylist(
                        indice = i + 1,
                        titulo = e.optString("title", "Faixa ${i + 1}"),
                        autor = e.optString("uploader", json.optString("uploader")),
                        duracaoSegundos = dur,
                        thumbnailUrl = thumb,
                        selecionado = true
                    )
                )
            }
            return InfoMidia(
                titulo = json.optString("title", "Playlist"),
                autor = json.optString("uploader", ""),
                duracaoSegundos = duracaoTotal.takeIf { it > 0L },
                thumbnailUrl = lista.firstOrNull()?.thumbnailUrl,
                isPlaylist = true,
                itensPlaylist = lista
            )
        }

        val duracao = if (json.has("duration") && !json.isNull("duration")) json.optLong("duration") else null
        return InfoMidia(
            titulo = json.optString("title", "Mídia"),
            autor = json.optString("uploader", ""),
            duracaoSegundos = duracao,
            thumbnailUrl = json.optString("thumbnail").ifBlank { null },
            isPlaylist = false
        )
    }

    fun montarRequest(
        url: String,
        pastaDestino: File,
        opcao: OpcaoDownload,
        nomePlaylist: String? = null
    ): YoutubeDLRequest {
        val request = YoutubeDLRequest(url)
        val template = if (!nomePlaylist.isNullOrBlank() && opcao.criarSubpastaPlaylist) {
            val pastaLimpa = nomePlaylist.replace(Regex("[\\\\/:*?\"<>|]"), "_")
            "${pastaDestino.absolutePath}/$pastaLimpa/%(playlist_index)02d - %(title)s.%(ext)s"
        } else {
            "${pastaDestino.absolutePath}/%(title)s.%(ext)s"
        }

        request.addOption("-o", template)
        request.addOption("--no-mtime")

        if (opcao.itensPlaylist.isNotEmpty()) {
            request.addOption("--yes-playlist")
            request.addOption("--playlist-items", opcao.itensPlaylist.joinToString(","))
        } else {
            request.addOption("--no-playlist")
        }

        if (opcao.tipo == "video") {
            when (opcao.formato) {
                "Original" -> request.addOption("-f", "bestvideo+bestaudio/best")
                "MP4" -> {
                    val filtroAltura = when (opcao.qualidade) {
                        "144p" -> "[height<=144]"
                        "360p" -> "[height<=360]"
                        "480p" -> "[height<=480]"
                        "720p" -> "[height<=720]"
                        "1080p" -> "[height<=1080]"
                        else -> ""
                    }
                    request.addOption(
                        "-f",
                        "bestvideo$filtroAltura[ext=mp4]+bestaudio[ext=m4a]/best$filtroAltura[ext=mp4]/best"
                    )
                    request.addOption("--merge-output-format", "mp4")
                }
                "MKV" -> {
                    request.addOption("-f", "bestvideo+bestaudio/best")
                    request.addOption("--merge-output-format", "mkv")
                }
                "WebM" -> {
                    request.addOption("-f", "bestvideo[ext=webm]+bestaudio[ext=webm]/best[ext=webm]/best")
                    request.addOption("--merge-output-format", "webm")
                }
                "3GP" -> {
                    request.addOption("-f", "worstvideo+worstaudio/worst")
                    request.addOption("--recode-video", "3gp")
                    request.addOption(
                        "--postprocessor-args",
                        "ffmpeg:-s 176x144 -r 15 -c:v mpeg4 -b:v 128k -c:a aac -b:a 32k -ar 22050"
                    )
                }
            }
        } else {
            request.addOption("-x")
            when (opcao.formato) {
                "MP3" -> {
                    request.addOption("--audio-format", "mp3")
                    request.addOption("--audio-quality", opcao.qualidade.uppercase(Locale.ROOT))
                }
                "OPUS" -> {
                    request.addOption("--audio-format", "opus")
                    request.addOption("--audio-quality", "0")
                }
                "AAC" -> {
                    request.addOption("--audio-format", "m4a")
                    request.addOption("--audio-quality", "0")
                }
            }

            // Capa e metadados ID3 no MP3/AAC/OPUS
            if (opcao.incorporarCapa) {
                request.addOption("--embed-thumbnail")
                request.addOption("--convert-thumbnails", "jpg")
            }
            if (opcao.gravarMetadados) {
                request.addOption("--embed-metadata")
            }
            val metaArgs = buildList {
                if (opcao.artistaPersonalizado.isNotBlank()) {
                    add("-metadata")
                    add("artist=${opcao.artistaPersonalizado.trim()}")
                }
                if (opcao.albumPersonalizado.isNotBlank()) {
                    add("-metadata")
                    add("album=${opcao.albumPersonalizado.trim()}")
                }
            }
            if (metaArgs.isNotEmpty()) {
                request.addOption("--postprocessor-args", "Metadata:" + metaArgs.joinToString(" "))
            }
        }

        return request
    }

    fun atualizarYtdlpManual(context: Context, canal: String): String {
        val updateChannel = if (canal == "nightly") {
            YoutubeDL.UpdateChannel.NIGHTLY
        } else {
            YoutubeDL.UpdateChannel.STABLE
        }
        val status = YoutubeDL.getInstance().updateYoutubeDL(context, updateChannel)
        return status?.name ?: "ALREADY_UP_TO_DATE"
    }

    fun exportarParaPastaPublica(
        context: Context,
        pastaOrigem: File,
        pastaRelativa: String,
        isAudio: Boolean
    ): List<File> {
        val resolver = context.contentResolver
        val exportados = mutableListOf<File>()
        pastaOrigem.walkTopDown()
            .filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }
            .forEach { arq ->
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val collection = if (isAudio) {
                            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                        } else {
                            MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                        }
                        val values = ContentValues().apply {
                            put(MediaStore.MediaColumns.DISPLAY_NAME, arq.name)
                            put(MediaStore.MediaColumns.RELATIVE_PATH, pastaRelativa)
                            if (isAudio) put(MediaStore.Audio.Media.IS_MUSIC, 1)
                        }
                        val uri = resolver.insert(collection, values)
                        if (uri != null) {
                            resolver.openOutputStream(uri)?.use { out ->
                                arq.inputStream().use { input -> input.copyTo(out) }
                            }
                        }
                    } else {
                        val base = Environment.getExternalStorageDirectory()
                        val destinoDir = File(base, pastaRelativa).apply { mkdirs() }
                        arq.copyTo(File(destinoDir, arq.name), overwrite = true)
                    }
                    exportados.add(arq)
                } catch (_: Exception) {
                    // Mantém arquivo na pasta privada caso haja restrição
                }
            }
        return exportados
    }
}