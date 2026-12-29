package com.example.eletrodown.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

private const val ENDERECO = "https://github.com/Zambiasi1377/Eletrodown/releases/latest/download/version.json"

private data class Versao(val numero: String, val novidades: String, val apkUrl: String, val bytes: Long)

private fun conectar(url: String): HttpURLConnection {
    val conexao = URL(url).openConnection() as HttpURLConnection
    conexao.setRequestProperty("User-Agent", "Eletrodown")
    conexao.connectTimeout = 15000
    conexao.readTimeout = 30000
    if (conexao.responseCode != 200) error("Resposta ${conexao.responseCode} do GitHub")
    return conexao
}

private fun buscarUltimaVersao(): Versao {
    val texto = conectar(ENDERECO).inputStream.bufferedReader().use { it.readText() }
    val json = JSONObject(texto)
    return Versao(
        numero = json.getString("versionName"),
        novidades = json.optString("notes"),
        apkUrl = json.getString("apkUrl"),
        bytes = json.optLong("sizeBytes")
    )
}

private fun maisNova(nova: String, atual: String): Boolean {
    val a = nova.split(".").map { it.toIntOrNull() ?: 0 }
    val b = atual.split(".").map { it.toIntOrNull() ?: 0 }
    for (i in 0 until maxOf(a.size, b.size)) {
        val diferenca = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
        if (diferenca != 0) return diferenca > 0
    }
    return false
}

private fun baixarApk(context: Context, url: String, progresso: (Float) -> Unit): File {
    val pasta = File(context.getExternalFilesDir(null), "atualizacao").apply { mkdirs() }
    val destino = File(pasta, "eletrodown.apk")
    val conexao = conectar(url)
    val total = conexao.contentLength
    conexao.inputStream.use { entrada ->
        destino.outputStream().use { saida ->
            val bloco = ByteArray(64 * 1024)
            var lidos = 0L
            var ultimo = -1
            while (true) {
                val n = entrada.read(bloco)
                if (n < 0) break
                saida.write(bloco, 0, n)
                lidos += n
                if (total > 0) {
                    val porcento = (lidos * 100 / total).toInt()
                    if (porcento != ultimo) {
                        ultimo = porcento
                        progresso(porcento / 100f)
                    }
                }
            }
            if (total > 0 && lidos < total) error("Download incompleto")
        }
    }
    return destino
}

private fun instalar(context: Context, apk: File) {
    // Na primeira vez, o Android exige liberar a instalação por este app
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
        )
        return
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", apk)
    context.startActivity(
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    )
}

@Composable
fun PainelAtualizacoes() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val atual = remember {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }
    var mensagem by remember { mutableStateOf("") }
    var nova by remember { mutableStateOf<Versao?>(null) }
    var ocupado by remember { mutableStateOf(false) }
    var progresso by remember { mutableFloatStateOf(0f) }
    var apk by remember { mutableStateOf<File?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Atualizações", style = MaterialTheme.typography.titleMedium)
        Text("Versão instalada: $atual")
        OutlinedButton(
            enabled = !ocupado,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                ocupado = true
                nova = null
                apk = null
                mensagem = "Procurando..."
                scope.launch {
                    val resultado = withContext(Dispatchers.IO) { runCatching { buscarUltimaVersao() } }
                    ocupado = false
                    resultado.onSuccess {
                        if (maisNova(it.numero, atual)) {
                            nova = it
                            val tamanho = if (it.bytes > 0) {
                                String.format(Locale.forLanguageTag("pt-BR"), " (%.1f MB)", it.bytes / (1024.0 * 1024.0))
                            } else ""
                            mensagem = "Versão ${it.numero} disponível$tamanho"
                        } else {
                            mensagem = "Tu já está na versão mais nova."
                        }
                    }.onFailure { mensagem = "Não deu para verificar: ${it.message}" }
                }
            }
        ) { Text("Procurar atualizações") }

        if (mensagem.isNotBlank()) Text(mensagem)

        nova?.let { versao ->
            Text("O que mudou:", style = MaterialTheme.typography.labelLarge)
            Text(versao.novidades, style = MaterialTheme.typography.bodySmall)
            if (ocupado) LinearProgressIndicator(progress = { progresso }, modifier = Modifier.fillMaxWidth())
            Button(
                enabled = !ocupado,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val pronto = apk
                    if (pronto != null) {
                        instalar(context, pronto)
                    } else {
                        ocupado = true
                        progresso = 0f
                        scope.launch {
                            val resultado = withContext(Dispatchers.IO) {
                                runCatching { baixarApk(context, versao.apkUrl) { progresso = it } }
                            }
                            ocupado = false
                            resultado.onSuccess {
                                apk = it
                                instalar(context, it)
                            }.onFailure { mensagem = "Falha ao baixar: ${it.message}" }
                        }
                    }
                }
            ) { Text(if (apk != null) "Instalar" else "Baixar e atualizar") }
        }
    }
}
