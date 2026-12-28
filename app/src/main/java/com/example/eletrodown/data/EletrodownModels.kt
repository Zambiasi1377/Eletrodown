package com.example.eletrodown.data

import com.example.eletrodown.ui.theme.EstiloDestaque
import com.example.eletrodown.ui.theme.TemaApp
import java.io.File

data class OpcaoDownload(
    val tipo: String, // "video" ou "audio"
    val formato: String, // Original, MP4, MKV, WebM, 3GP, MP3, OPUS, AAC
    val qualidade: String, // 144p..Original, 32k..320k
    val incorporarCapa: Boolean = true,
    val gravarMetadados: Boolean = true,
    val artistaPersonalizado: String = "",
    val albumPersonalizado: String = "",
    val itensPlaylist: List<Int> = emptyList(),
    val criarSubpastaPlaylist: Boolean = true
)

data class ItemPlaylist(
    val indice: Int,
    val titulo: String,
    val autor: String,
    val duracaoSegundos: Long?,
    val thumbnailUrl: String?,
    val selecionado: Boolean = true
)

data class FormatoInfo(
    val ext: String,
    val altura: Int,
    val temVideo: Boolean,
    val temAudio: Boolean,
    val bytes: Long
)

data class ResultadoExportacao(
    val salvos: List<File>,
    val pastas: Set<String>,
    val falhas: Int
)

data class InfoMidia(
    val titulo: String,
    val autor: String = "",
    val duracaoSegundos: Long? = null,
    val thumbnailUrl: String? = null,
    val isPlaylist: Boolean = false,
    val itensPlaylist: List<ItemPlaylist> = emptyList(),
    val formatos: List<FormatoInfo> = emptyList()
)

data class RegistroHistorico(
    val caminho: String,
    val nome: String,
    val tipo: String, // "video" ou "audio"
    val formato: String,
    val tamanhoBytes: Long,
    val modificadoEm: Long,
    val thumbnailUrl: String? = null,
    val autor: String = "",
    val pasta: String = ""
) {
    val arquivo: File get() = File(caminho)
}

data class ConfigEletrodown(
    val pastaVideo: String = "Download/Eletrodown",
    val pastaAudio: String = "Music/Eletrodown",
    val subpastaPorPlaylist: Boolean = true,
    val tema: TemaApp = TemaApp.ESCURO,
    val destaque: EstiloDestaque = EstiloDestaque.ELETRICO,
    val formatoVideoPadrao: String = "MP4",
    val qualidadeVideoPadrao: String = "720p",
    val formatoAudioPadrao: String = "MP3",
    val bitrateAudioPadrao: String = "192k",
    val incorporarCapaPadrao: Boolean = true,
    val gravarMetadadosPadrao: Boolean = true,
    val canalYtdlp: String = "stable", // "stable" ou "nightly"
    val ultimaAtualizacaoYtdlp: String = "Nunca verificado"
)