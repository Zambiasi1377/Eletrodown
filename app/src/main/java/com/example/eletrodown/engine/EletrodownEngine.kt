package com.example.eletrodown.engine

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.eletrodown.data.FormatoInfo
import com.example.eletrodown.data.InfoMidia
import com.example.eletrodown.data.ResultadoExportacao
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
            isPlaylist = false,
            formatos = lerFormatos(json, duracao)
        )
    }

    private fun lerFormatos(json: JSONObject, duracao: Long?): List<FormatoInfo> {
        val array = json.optJSONArray("formats") ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val f = array.optJSONObject(i) ?: return@mapNotNull null
            var bytes = f.optLong("filesize", 0L)
            if (bytes <= 0L) bytes = f.optLong("filesize_approx", 0L)
            // Sem tamanho informado: estima pela taxa de bits (kbit/s) e duração
            if (bytes <= 0L) bytes = (f.optDouble("tbr", 0.0) * 125 * (duracao ?: 0L)).toLong()
            val temVideo = f.optString("vcodec") != "none"
            val temAudio = f.optString("acodec") != "none"
            if (bytes <= 0L || (!temVideo && !temAudio)) null
            else FormatoInfo(f.optString("ext"), f.optInt("height", 0), temVideo, temAudio, bytes)
        }
    }

    /** Tamanho aproximado em bytes, ou null quando não dá para estimar. */
    fun estimarTamanho(info: InfoMidia, tipo: String, formato: String, qualidade: String, selecionados: Set<Int>): Long? {
        val duracao = if (info.isPlaylist) {
            val itens = info.itensPlaylist.filter { it.indice in selecionados }
            if (itens.isEmpty() || itens.any { it.duracaoSegundos == null }) null
            else itens.sumOf { it.duracaoSegundos ?: 0L }
        } else info.duracaoSegundos

        if (tipo == "audio") {
            if (formato == "MP3") {
                val kbps = qualidade.removeSuffix("k").toLongOrNull() ?: return null
                return duracao?.let { it * kbps * 125 }
            }
            return info.formatos.filter { it.temAudio && !it.temVideo }.maxOfOrNull { it.bytes }
        }
        if (formato == "3GP") return duracao?.let { it * 160 * 125 }

        val limite = if (formato == "MP4") qualidade.removeSuffix("p").toIntOrNull() ?: Int.MAX_VALUE else Int.MAX_VALUE
        val extVideo = when (formato) { "MP4" -> "mp4"; "WebM" -> "webm"; else -> null }
        val extAudio = when (formato) { "MP4" -> "m4a"; "WebM" -> "webm"; else -> null }
        val video = info.formatos
            .filter { it.temVideo && it.altura <= limite && (extVideo == null || it.ext == extVideo) }
            .maxWithOrNull(compareBy<FormatoInfo> { it.altura }.thenBy { it.bytes }) ?: return null
        if (video.temAudio) return video.bytes
        val audio = info.formatos
            .filter { it.temAudio && !it.temVideo && (extAudio == null || it.ext == extAudio) }
            .maxOfOrNull { it.bytes } ?: 0L
        return video.bytes + audio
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
                    add(entreAspas("artist=${opcao.artistaPersonalizado.trim()}"))
                }
                if (opcao.albumPersonalizado.isNotBlank()) {
                    add("-metadata")
                    add(entreAspas("album=${opcao.albumPersonalizado.trim()}"))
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

    /** Mantém o valor como um argumento só, mesmo com espaços ou apóstrofos. */
    private fun entreAspas(valor: String) = "'" + valor.replace("'", "'\"'\"'") + "'"

    fun exportarParaPastaPublica(
        context: Context,
        pastaOrigem: File,
        pastaEscolhida: String,
        isAudio: Boolean
    ): ResultadoExportacao {
        val resolver = context.contentResolver
        val salvos = mutableListOf<File>()
        val pastas = mutableSetOf<String>()
        var falhas = 0
        val midias = setOf("mp3", "opus", "m4a", "aac", "ogg", "mp4", "mkv", "webm", "3gp", "mov", "flv")

        // O Android só aceita certas pastas principais para cada tipo de arquivo
        val aceitas = if (isAudio) listOf("Music", "Download", "Podcasts") else listOf("Download", "Movies", "DCIM")
        val limpa = pastaEscolhida.trim().trim('/')
        val pastaBase = if (limpa.substringBefore('/') in aceitas) limpa
            else if (isAudio) "Music/Eletrodown" else "Download/Eletrodown"

        pastaOrigem.walkTopDown()
            .filter { it.isFile && it.extension.lowercase(Locale.ROOT) in midias }
            .forEach { arq ->
                // Mantém a subpasta da playlist
                val sub = arq.parentFile?.relativeTo(pastaOrigem)?.path.orEmpty()
                val destino = if (sub.isEmpty()) pastaBase else "$pastaBase/$sub"
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val volume = MediaStore.VOLUME_EXTERNAL_PRIMARY
                        val collection = when {
                            destino.startsWith("Download") -> MediaStore.Downloads.getContentUri(volume)
                            isAudio -> MediaStore.Audio.Media.getContentUri(volume)
                            else -> MediaStore.Video.Media.getContentUri(volume)
                        }
                        val values = ContentValues().apply {
                            put(MediaStore.MediaColumns.DISPLAY_NAME, arq.name)
                            put(MediaStore.MediaColumns.RELATIVE_PATH, destino)
                        }
                        val uri = resolver.insert(collection, values) ?: error("Não foi possível criar o arquivo")
                        try {
                            val saida = resolver.openOutputStream(uri) ?: error("Não foi possível gravar o arquivo")
                            saida.use { out -> arq.inputStream().use { it.copyTo(out) } }
                        } catch (e: Exception) {
                            resolver.delete(uri, null, null)
                            throw e
                        }
                    } else {
                        val dir = File(Environment.getExternalStorageDirectory(), destino).apply { mkdirs() }
                        arq.copyTo(File(dir, arq.name), overwrite = true)
                    }
                    salvos.add(arq)
                    pastas.add(destino)
                } catch (_: Exception) {
                    // Guarda o arquivo na pasta do app para não perder o download
                    val tipoDir = if (isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_DOWNLOADS
                    val reserva = File(context.getExternalFilesDir(tipoDir), "Eletrodown").apply { mkdirs() }
                    arq.copyTo(File(reserva, arq.name), overwrite = true)
                    falhas++
                }
            }
        return ResultadoExportacao(salvos, pastas, falhas)
    }
}
