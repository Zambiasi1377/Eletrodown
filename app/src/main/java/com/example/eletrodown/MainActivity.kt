package com.example.eletrodown

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class OpcaoDownload(
    val tipo: String, // "video" ou "audio"
    val formato: String, // Original, MP4, MKV, WebM, 3GP, MP3, OPUS, AAC
    val qualidade: String // 144p..Original, 32k..320k, etc.
)

data class ItemHistorico(
    val arquivo: File,
    val nome: String = arquivo.name
)

data class InfoMidia(
    val titulo: String,
    val duracaoSegundos: Long?
)

class MainActivity : ComponentActivity() {
    private val linkCompartilhado = mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        capturarIntentCompartilhamento(intent)

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    TelaEletrodown(linkInicial = linkCompartilhado.value)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        capturarIntentCompartilhamento(intent)
    }

    private fun capturarIntentCompartilhamento(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getStringExtra(Intent.EXTRA_TEXT)?.let { texto ->
                linkCompartilhado.value = texto.trim()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelaEletrodown(linkInicial: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var url by remember { mutableStateOf(linkInicial) }
    var status by remember { mutableStateOf("Pronto pra baixar.") }
    var progresso by remember { mutableStateOf(0f) }
    var baixando by remember { mutableStateOf(false) }
    var erroCompleto by remember { mutableStateOf<String?>(null) }
    var processoIdAtual by remember { mutableStateOf<String?>(null) }

    var mostrarModalFormato by remember { mutableStateOf(false) }
    var infoMidia by remember { mutableStateOf<InfoMidia?>(null) }
    var carregandoInfo by remember { mutableStateOf(false) }

    var historico by remember { mutableStateOf(listarHistorico(context)) }

    LaunchedEffect(linkInicial) {
        if (linkInicial.isNotBlank()) {
            url = linkInicial
        }
    }

    fun limparArquivosPart(pasta: File) {
        pasta.listFiles()?.forEach { arquivo ->
            if (arquivo.name.endsWith(".part") || arquivo.name.endsWith(".ytdl")) {
                arquivo.delete()
            }
        }
    }

    fun iniciarDownload(opcao: OpcaoDownload) {
        val linkLimpo = url.trim()
        if (linkLimpo.isBlank()) {
            Toast.makeText(context, "Cola um link primeiro, gênio.", Toast.LENGTH_SHORT).show()
            return
        }

        val tipoDir = if (opcao.tipo == "audio") Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_DOWNLOADS
        val pastaDestino = File(context.getExternalFilesDir(tipoDir), "Eletrodown")
        if (!pastaDestino.exists()) pastaDestino.mkdirs()

        val idProcesso = "eletro_${System.currentTimeMillis()}"
        processoIdAtual = idProcesso
        baixando = true
        erroCompleto = null
        progresso = 0f
        status = "Preparando ${opcao.formato}..."

        scope.launch(Dispatchers.IO) {
            try {
                withContext(Dispatchers.Main) {
                    status = "Atualizando motor yt-dlp..."
                }
                try {
                    YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
                } catch (_: Exception) {
                    // Se não conseguir atualizar agora, segue com o binário atual
                }

                val request = YoutubeDLRequest(linkLimpo)
                request.addOption("-o", "${pastaDestino.absolutePath}/%(title)s.%(ext)s")
                request.addOption("--no-mtime")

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
                                "bestvideo${filtroAltura}[ext=mp4]+bestaudio[ext=m4a]/best${filtroAltura}[ext=mp4]/best"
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
                }

                YoutubeDL.getInstance().execute(request, idProcesso) { progress, etaInSeconds, line ->
                    scope.launch(Dispatchers.Main) {
                        progresso = (progress / 100f).coerceIn(0f, 1f)
                        status = if (etaInSeconds > 0) {
                            "Baixando... ${progress.toInt()}% (faltam ${etaInSeconds}s)"
                        } else {
                            line.take(60)
                        }
                    }
                }

                exportarParaPublica(context, pastaDestino, opcao.tipo)

                withContext(Dispatchers.Main) {
                    val nomePasta = if (opcao.tipo == "audio") "Music/Eletrodown" else "Download/Eletrodown"
                    status = "Concluído! Salvo em $nomePasta."
                    progresso = 1f
                    baixando = false
                    processoIdAtual = null
                    historico = listarHistorico(context)
                }
            } catch (e: Exception) {
                limparArquivosPart(pastaDestino)
                withContext(Dispatchers.Main) {
                    baixando = false
                    processoIdAtual = null
                    val msg = e.message ?: "Erro desconhecido"
                    if (msg.contains("cancel", ignoreCase = true) || msg.contains("destroyed", ignoreCase = true)) {
                        status = "Download cancelado (lixo .part limpo)."
                    } else {
                        status = "Deu ruim no download."
                        erroCompleto = e.stackTraceToString()
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Eletrodown", style = MaterialTheme.typography.headlineMedium)

        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text("Link do vídeo ou áudio") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val texto = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                    if (texto.isNotBlank()) url = texto.trim()
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Colar")
            }

            Button(
                onClick = {
                    if (url.isBlank()) {
                        Toast.makeText(context, "Sem link não tem milagre.", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    mostrarModalFormato = true
                    carregandoInfo = true
                    infoMidia = null
                    scope.launch(Dispatchers.IO) {
                        val info = try {
                            val raw = YoutubeDL.getInstance().getInfo(url.trim())
                            InfoMidia(
                                titulo = raw.title ?: "Sem título",
                                duracaoSegundos = raw.duration?.toLong()?.takeIf { it > 0 }
                            )
                        } catch (_: Exception) {
                            InfoMidia(titulo = "Não deu pra puxar o título agora", duracaoSegundos = null)
                        }
                        withContext(Dispatchers.Main) {
                            infoMidia = info
                            carregandoInfo = false
                        }
                    }
                },
                enabled = !baixando,
                modifier = Modifier.weight(1f)
            ) {
                Text("Baixar")
            }
        }

        if (baixando) {
            LinearProgressIndicator(
                progress = { progresso },
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    processoIdAtual?.let { id ->
                        YoutubeDL.getInstance().destroyProcessById(id)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Cancelar download")
            }
        }

        Text(status, style = MaterialTheme.typography.bodyMedium)

        if (erroCompleto != null) {
            OutlinedButton(onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Erro Eletrodown", erroCompleto))
                Toast.makeText(context, "Erro copiado!", Toast.LENGTH_SHORT).show()
            }) {
                Text("Copiar erro")
            }
        }

        HorizontalDivider()
        Text("Histórico recente", style = MaterialTheme.typography.titleMedium)

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(historico, key = { it.arquivo.absolutePath }) { item ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = item.nome,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { abrirArquivo(context, item.arquivo) }) {
                                Text("Abrir")
                            }
                            TextButton(onClick = { compartilharArquivo(context, item.arquivo) }) {
                                Text("Compartilhar")
                            }
                            TextButton(onClick = {
                                if (item.arquivo.delete()) {
                                    historico = listarHistorico(context)
                                }
                            }) {
                                Text("Apagar")
                            }
                        }
                    }
                }
            }
        }
    }

    if (mostrarModalFormato) {
        ModalBottomSheet(onDismissRequest = { mostrarModalFormato = false }) {
            var aba by remember { mutableStateOf("video") }
            val formatosVideo = listOf("Original", "MP4", "MKV", "WebM", "3GP")
            val resolucoesMp4 = listOf("144p", "360p", "480p", "720p", "1080p", "Original")
            val formatosAudio = listOf("MP3", "OPUS", "AAC")
            val bitratesMp3 = listOf("32k", "64k", "96k", "128k", "192k", "320k")

            var formatoSelecionado by remember { mutableStateOf("MP4") }
            var qualidadeSelecionada by remember { mutableStateOf("720p") }

            val tamanhoEstimadoTexto = remember(aba, formatoSelecionado, qualidadeSelecionada, infoMidia?.duracaoSegundos) {
                estimarTamanhoTexto(
                    tipo = aba,
                    formato = formatoSelecionado,
                    qualidade = qualidadeSelecionada,
                    duracaoSegundos = infoMidia?.duracaoSegundos
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Escolha o formato de saída", style = MaterialTheme.typography.titleLarge)

                if (carregandoInfo) {
                    Text("Buscando título e duração...", style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(
                        text = infoMidia?.titulo.orEmpty(),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = aba == "video",
                            onClick = {
                                aba = "video"
                                formatoSelecionado = "MP4"
                                qualidadeSelecionada = "720p"
                            },
                            label = { Text("Vídeo") }
                        )
                        FilterChip(
                            selected = aba == "audio",
                            onClick = {
                                aba = "audio"
                                formatoSelecionado = "MP3"
                                qualidadeSelecionada = "128k"
                            },
                            label = { Text("Áudio") }
                        )
                    }

                    Text(
                        text = tamanhoEstimadoTexto,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val listaFormatos = if (aba == "video") formatosVideo else formatosAudio
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listaFormatos) { fmt ->
                        FilterChip(
                            selected = formatoSelecionado == fmt,
                            onClick = {
                                formatoSelecionado = fmt
                                if (fmt == "MP4") qualidadeSelecionada = "720p"
                                if (fmt == "MP3") qualidadeSelecionada = "128k"
                            },
                            label = { Text(fmt) }
                        )
                    }
                }

                if (aba == "video" && formatoSelecionado == "MP4") {
                    Text("Resolução:", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(resolucoesMp4) { res ->
                            FilterChip(
                                selected = qualidadeSelecionada == res,
                                onClick = { qualidadeSelecionada = res },
                                label = { Text(res) }
                            )
                        }
                    }
                }

                if (aba == "audio" && formatoSelecionado == "MP3") {
                    Text("Taxa de bits (MP3):", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(bitratesMp3) { br ->
                            FilterChip(
                                selected = qualidadeSelecionada == br,
                                onClick = { qualidadeSelecionada = br },
                                label = { Text(br) }
                            )
                        }
                    }
                }

                val resumoBotao = if (aba == "video" && formatoSelecionado == "MP4") {
                    "Confirmar e baixar (MP4 - $qualidadeSelecionada • $tamanhoEstimadoTexto)"
                } else if (aba == "audio" && formatoSelecionado == "MP3") {
                    "Confirmar e baixar (MP3 - $qualidadeSelecionada • $tamanhoEstimadoTexto)"
                } else {
                    "Confirmar e baixar ($formatoSelecionado • $tamanhoEstimadoTexto)"
                }

                Button(
                    onClick = {
                        mostrarModalFormato = false
                        iniciarDownload(OpcaoDownload(aba, formatoSelecionado, qualidadeSelecionada))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(resumoBotao, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

private fun exportarParaPublica(context: Context, pastaOrigem: File, tipo: String) {
    val subDir = if (tipo == "audio") Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_DOWNLOADS
    val resolver = context.contentResolver
    pastaOrigem.listFiles()
        ?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }
        ?.forEach { arq ->
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val collection = if (tipo == "audio") {
                        MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    } else {
                        MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    }
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, arq.name)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, "$subDir/Eletrodown")
                        if (tipo == "audio") put(MediaStore.Audio.Media.IS_MUSIC, 1)
                    }
                    val uri = resolver.insert(collection, values)
                    if (uri != null) {
                        resolver.openOutputStream(uri)?.use { out ->
                            arq.inputStream().use { input -> input.copyTo(out) }
                        }
                    }
                } else {
                    val destino = File(Environment.getExternalStoragePublicDirectory(subDir), "Eletrodown").apply { mkdirs() }
                    arq.copyTo(File(destino, arq.name), overwrite = true)
                }
            } catch (_: Exception) {
                // Se o Android barrar a exportação, o arquivo continua salvo na pasta privada e no histórico
            }
        }
}

private fun estimarTamanhoTexto(
    tipo: String,
    formato: String,
    qualidade: String,
    duracaoSegundos: Long?
): String {
    val seg = duracaoSegundos ?: return "~?"
    val kbpsTotal = if (tipo == "audio") {
        when (formato) {
            "MP3" -> qualidade.removeSuffix("k").toDoubleOrNull() ?: 128.0
            "OPUS" -> 128.0
            "AAC" -> 160.0
            else -> 128.0
        }
    } else {
        when (formato) {
            "3GP" -> 160.0
            "MP4" -> when (qualidade) {
                "144p" -> 250.0
                "360p" -> 700.0
                "480p" -> 1200.0
                "720p" -> 2500.0
                "1080p" -> 5000.0
                else -> 6500.0
            }
            "WebM" -> 2800.0
            "MKV" -> 4200.0
            "Original" -> 6500.0
            else -> 2500.0
        }
    }

    val bytes = (kbpsTotal * 1000.0 / 8.0) * seg
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(Locale.ROOT, "~%.2f GB", mb / 1024.0)
    } else {
        String.format(Locale.ROOT, "~%.0f MB", mb)
    }
}

private fun listarHistorico(context: Context): List<ItemHistorico> {
    val pastaVideoPublica = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Eletrodown")
    val pastaAudioPublica = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Eletrodown")
    val pastaVideoPrivada = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "Eletrodown")
    val pastaAudioPrivada = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "Eletrodown")

    val todos = listOf(pastaVideoPublica, pastaAudioPublica, pastaVideoPrivada, pastaAudioPrivada)
        .flatMap { it.listFiles().orEmpty().toList() }
        .filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }

    return todos.sortedByDescending { it.lastModified() }.map { ItemHistorico(it) }
}

private fun abrirArquivo(context: Context, arquivo: File) {
    try {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", arquivo)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "*/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Abrir com"))
    } catch (_: Exception) {
        Toast.makeText(context, "Configura o FileProvider no Manifest pra abrir.", Toast.LENGTH_SHORT).show()
    }
}

private fun compartilharArquivo(context: Context, arquivo: File) {
    try {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", arquivo)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "*/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Compartilhar"))
    } catch (_: Exception) {
        Toast.makeText(context, "Configura o FileProvider no Manifest pra compartilhar.", Toast.LENGTH_SHORT).show()
    }
}