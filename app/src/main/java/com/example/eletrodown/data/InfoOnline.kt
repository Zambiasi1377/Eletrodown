package com.example.eletrodown.data

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class InfoFaixa(
    val artista: String,
    val titulo: String,
    val album: String,
    val ano: String,
    val capaUrl: String
)

object InfoOnline {
    private val lixo = "official|oficial|video|vídeo|audio|áudio|lyrics?|letra|remaster(ed)?|live|ao vivo|hd|4k|clipe|visualizer|mv"

    /** Só apaga palavras como "official" quando estão entre parênteses ou colchetes. */
    fun limparTitulo(bruto: String): String = bruto
        .replace(Regex("^\\d{1,3}\\s+-\\s+"), "")
        .replace(Regex("[(\\[][^)\\]]*\\b($lixo)\\b[^)\\]]*[)\\]]", RegexOption.IGNORE_CASE), " ")
        .replace('_', ' ')
        .replace(Regex("\\s{2,}"), " ")
        .trim()

    fun buscar(termo: String): List<InfoFaixa> {
        val consulta = URLEncoder.encode(termo, "UTF-8")
        val conexao = URL("https://itunes.apple.com/search?term=$consulta&media=music&entity=song&country=BR&limit=5")
            .openConnection() as HttpURLConnection
        conexao.connectTimeout = 15000
        conexao.readTimeout = 20000
        val codigo = conexao.responseCode
        if (codigo == 403 || codigo == 429) error("Muitas buscas seguidas. Espera um minuto.")
        if (codigo != 200) error("A busca respondeu com erro $codigo.")
        val texto = conexao.inputStream.bufferedReader().use { it.readText() }
        val resultados = JSONObject(texto).getJSONArray("results")
        return (0 until resultados.length()).map { i ->
            val r = resultados.getJSONObject(i)
            InfoFaixa(
                artista = r.optString("artistName"),
                titulo = r.optString("trackName"),
                album = r.optString("collectionName"),
                ano = r.optString("releaseDate").take(4),
                capaUrl = r.optString("artworkUrl100").replace("100x100bb", "600x600bb")
            )
        }
    }

    fun baixarCapa(url: String): ByteArray? = runCatching {
        val conexao = URL(url).openConnection() as HttpURLConnection
        conexao.connectTimeout = 15000
        conexao.readTimeout = 20000
        conexao.inputStream.use { it.readBytes() }
    }.getOrNull()
}
