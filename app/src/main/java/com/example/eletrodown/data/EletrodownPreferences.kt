package com.example.eletrodown.data

import android.content.Context
import com.example.eletrodown.ui.theme.EstiloDestaque
import com.example.eletrodown.ui.theme.TemaApp
import org.json.JSONObject

class EletrodownPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("eletrodown_prefs", Context.MODE_PRIVATE)

    fun carregar(): ConfigEletrodown {
        val temaCodigo = prefs.getString("tema", TemaApp.ESCURO.codigo)
        val destaqueCodigo = prefs.getString("destaque", EstiloDestaque.ELETRICO.codigo)
        return ConfigEletrodown(
            pastaVideo = prefs.getString("pasta_video", "Download/Eletrodown") ?: "Download/Eletrodown",
            pastaAudio = prefs.getString("pasta_audio", "Music/Eletrodown") ?: "Music/Eletrodown",
            subpastaPorPlaylist = prefs.getBoolean("subpasta_playlist", true),
            tema = TemaApp.entries.firstOrNull { it.codigo == temaCodigo } ?: TemaApp.ESCURO,
            destaque = EstiloDestaque.entries.firstOrNull { it.codigo == destaqueCodigo } ?: EstiloDestaque.ELETRICO,
            formatoVideoPadrao = prefs.getString("fmt_video", "MP4") ?: "MP4",
            qualidadeVideoPadrao = prefs.getString("qtd_video", "720p") ?: "720p",
            formatoAudioPadrao = prefs.getString("fmt_audio", "MP3") ?: "MP3",
            bitrateAudioPadrao = prefs.getString("br_audio", "192k") ?: "192k",
            incorporarCapaPadrao = prefs.getBoolean("embed_cover", true),
            gravarMetadadosPadrao = prefs.getBoolean("embed_meta", true),
            canalYtdlp = prefs.getString("canal_ytdlp", "stable") ?: "stable",
            ultimaAtualizacaoYtdlp = prefs.getString("ultima_att_ytdlp", "Nunca verificado") ?: "Nunca verificado"
        )
    }

    fun salvar(config: ConfigEletrodown) {
        prefs.edit()
            .putString("pasta_video", config.pastaVideo)
            .putString("pasta_audio", config.pastaAudio)
            .putBoolean("subpasta_playlist", config.subpastaPorPlaylist)
            .putString("tema", config.tema.codigo)
            .putString("destaque", config.destaque.codigo)
            .putString("fmt_video", config.formatoVideoPadrao)
            .putString("qtd_video", config.qualidadeVideoPadrao)
            .putString("fmt_audio", config.formatoAudioPadrao)
            .putString("br_audio", config.bitrateAudioPadrao)
            .putBoolean("embed_cover", config.incorporarCapaPadrao)
            .putBoolean("embed_meta", config.gravarMetadadosPadrao)
            .putString("canal_ytdlp", config.canalYtdlp)
            .putString("ultima_att_ytdlp", config.ultimaAtualizacaoYtdlp)
            .apply()
    }

    // Guarda thumbnail e autor por nome de arquivo para exibir no histórico
    fun salvarMetaArquivo(nomeArquivo: String, thumbnailUrl: String?, autor: String) {
        val raw = prefs.getString("historico_meta", "{}") ?: "{}"
        val json = runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
        json.put(nomeArquivo, JSONObject().apply {
            put("thumb", thumbnailUrl.orEmpty())
            put("autor", autor)
        })
        prefs.edit().putString("historico_meta", json.toString()).apply()
    }

    fun lerMetaArquivo(nomeArquivo: String): Pair<String?, String> {
        val raw = prefs.getString("historico_meta", "{}") ?: "{}"
        val json = runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
        val item = json.optJSONObject(nomeArquivo) ?: return null to ""
        return item.optString("thumb").ifBlank { null } to item.optString("autor")
    }
}