package com.example.eletrodown

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.eletrodown.data.*
import com.example.eletrodown.engine.EletrodownEngine
import com.example.eletrodown.ui.PainelAtualizacoes
import com.example.eletrodown.ui.AreaMusica
import com.example.eletrodown.ui.BuscarInfoDialog
import com.example.eletrodown.ui.Miniatura
import com.example.eletrodown.ui.PainelDetalhes
import com.example.eletrodown.ui.PermissaoHistorico
import com.example.eletrodown.ui.registrar
import com.example.eletrodown.ui.theme.EletrodownTheme
import com.example.eletrodown.ui.theme.EstiloDestaque
import com.example.eletrodown.ui.theme.TemaApp
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val linkCompartilhado = mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        capturarIntent(intent)
        setContent {
            val prefs = remember { EletrodownPreferences(this) }
            var config by remember { mutableStateOf(prefs.carregar()) }

            EletrodownTheme(tema = config.tema, destaque = config.destaque) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    EletrodownScaffold(
                        linkInicial = linkCompartilhado.value,
                        config = config,
                        onConfigChange = { nova ->
                            config = nova
                            prefs.salvar(nova)
                        },
                        prefs = prefs
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        capturarIntent(intent)
    }

    private fun capturarIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getStringExtra(Intent.EXTRA_TEXT)?.let { linkCompartilhado.value = it.trim() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EletrodownScaffold(
    linkInicial: String,
    config: ConfigEletrodown,
    onConfigChange: (ConfigEletrodown) -> Unit,
    prefs: EletrodownPreferences
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var abaAtual by remember { mutableIntStateOf(0) } // 0=Baixar, 1=Histórico, 2=Ajustes
    var url by remember { mutableStateOf(linkInicial) }
    var baixando by remember { mutableStateOf(false) }
    var progresso by remember { mutableFloatStateOf(0f) }
    var status by remember { mutableStateOf("Pronto para baixar.") }
    var processoId by remember { mutableStateOf<String?>(null) }
    var erroLog by remember { mutableStateOf<String?>(null) }
    val detalhes = remember { mutableStateListOf<String>() }
    var mostrarModal by remember { mutableStateOf(false) }
    var carregandoInfo by remember { mutableStateOf(false) }
    var infoMidia by remember { mutableStateOf<InfoMidia?>(null) }
    var historico by remember { mutableStateOf(listarHistorico(context, prefs)) }

    // Músicas esperando a busca de informações
    val paraBuscar = remember { mutableStateListOf<File>() }

    // Filtros do histórico
    var buscaHistorico by remember { mutableStateOf("") }
    var filtroTipo by remember { mutableStateOf("todos") } // todos, video, audio
    var atualizandoMotor by remember { mutableStateOf(false) }

    LaunchedEffect(linkInicial) {
        if (linkInicial.isNotBlank()) url = linkInicial
    }

    paraBuscar.firstOrNull()?.let { arquivo ->
        key(arquivo.absolutePath) {
            BuscarInfoDialog(
                arquivo = arquivo,
                aoFechar = { paraBuscar.remove(arquivo) },
                aoSalvar = {
                    paraBuscar.remove(arquivo)
                    historico = listarHistorico(context, prefs)
                }
            )
        }
    }

    fun iniciarDownload(opcao: OpcaoDownload) {
        val linkLimpo = url.trim()
        if (linkLimpo.isBlank()) {
            Toast.makeText(context, "Cole um link primeiro.", Toast.LENGTH_SHORT).show()
            return
        }
        val tipoDir = if (opcao.tipo == "audio") Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_DOWNLOADS
        // Pasta temporária exclusiva deste download: nada antigo é copiado de novo
        val pastaTemp = File(context.getExternalFilesDir(tipoDir), "temp/eletro_${System.currentTimeMillis()}").apply { mkdirs() }
        val pastaPublica = if (opcao.tipo == "audio") config.pastaAudio else config.pastaVideo
        val idProc = "eletro_${System.currentTimeMillis()}"
        processoId = idProc
        baixando = true
        erroLog = null
        progresso = 0f
        status = "Preparando ${opcao.formato}..."
        detalhes.clear()
        detalhes.registrar("Preparando ${opcao.formato}...")

        scope.launch(Dispatchers.IO) {
            val antes = listarHistorico(context, prefs).map { it.caminho }.toSet()
            try {
                val request = EletrodownEngine.montarRequest(
                    url = linkLimpo,
                    pastaDestino = pastaTemp,
                    opcao = opcao,
                    nomePlaylist = if (infoMidia?.isPlaylist == true) infoMidia?.titulo else null
                )
                YoutubeDL.getInstance().execute(request, idProc) { progress, eta, line ->
                    scope.launch(Dispatchers.Main) {
                        detalhes.registrar(line)
                        progresso = (progress / 100f).coerceIn(0f, 1f)
                        status = if (eta > 0) {
                            "Baixando... ${progress.toInt()}% (faltam ${eta}s)"
                        } else line.take(64)
                    }
                }
                val resultado = EletrodownEngine.exportarParaPastaPublica(
                    context, pastaTemp, pastaPublica, opcao.tipo == "audio"
                )
                resultado.salvos.forEach { arq ->
                    prefs.salvarMetaArquivo(arq.name, infoMidia?.thumbnailUrl, infoMidia?.authorOrEmpty().orEmpty())
                }
                withContext(Dispatchers.Main) {
                    status = when {
                        resultado.falhas > 0 -> "${resultado.falhas} arquivo(s) não foram para a pasta pública. Veja no histórico."
                        resultado.salvos.isEmpty() -> "Nenhum arquivo foi gerado."
                        else -> "Salvo em ${resultado.pastas.joinToString()}"
                    }
                    detalhes.registrar(status)
                    progresso = 1f
                    baixando = false
                    processoId = null
                    historico = listarHistorico(context, prefs)
                    paraBuscar.addAll(
                        historico.filter { it.caminho !in antes && it.arquivo.extension.equals("mp3", true) }
                            .map { it.arquivo }
                    )
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    baixando = false
                    processoId = null
                    val msg = e.message.orEmpty()
                    if (msg.contains("cancel", true) || msg.contains("destroyed", true)) {
                        status = "Download cancelado."
                    } else {
                        status = "Falha no download."
                        erroLog = e.stackTraceToString()
                        msg.lines().forEach { detalhes.registrar(it) }
                    }
                    detalhes.registrar(status)
                }
            } finally {
                pastaTemp.deleteRecursively()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Eletrodown", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                NavigationBarItem(
                    selected = abaAtual == 0,
                    onClick = { abaAtual = 0 },
                    icon = { Icon(Icons.Rounded.Download, null) },
                    label = { Text("Baixar") }
                )
                NavigationBarItem(
                    selected = abaAtual == 1,
                    onClick = { abaAtual = 1 },
                    icon = { Icon(Icons.Rounded.History, null) },
                    label = { Text("Histórico") }
                )
                NavigationBarItem(
                    selected = abaAtual == 2,
                    onClick = { abaAtual = 2 },
                    icon = { Icon(Icons.Rounded.Tune, null) },
                    label = { Text("Ajustes") }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (abaAtual) {
                0 -> {
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("Link do vídeo, áudio ou playlist") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val texto = cm.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                                if (texto.isNotBlank()) url = texto.trim()
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Colar") }

                        Button(
                            onClick = {
                                if (url.isBlank()) return@Button
                                mostrarModal = true
                                carregandoInfo = true
                                infoMidia = null
                                scope.launch(Dispatchers.IO) {
                                    val info = runCatching { EletrodownEngine.buscarInfo(url.trim()) }.getOrNull()
                                    withContext(Dispatchers.Main) {
                                        infoMidia = info
                                        carregandoInfo = false
                                    }
                                }
                            },
                            enabled = !baixando,
                            modifier = Modifier.weight(1f)
                        ) { Text("Escolher formato") }
                    }

                    if (baixando) {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                infoMidia?.thumbnailUrl?.let { thumb ->
                                    AsyncImage(
                                        model = thumb,
                                        contentDescription = infoMidia?.titulo,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(140.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                }
                                LinearProgressIndicator(progress = { progresso }, modifier = Modifier.fillMaxWidth())
                                Text(status, style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = { processoId?.let { YoutubeDL.getInstance().destroyProcessById(it) } }) {
                                    Text("Cancelar", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    } else {
                        Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    PainelDetalhes(detalhes)

                    erroLog?.let { log ->
                        OutlinedButton(onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Erro Eletrodown", log))
                            Toast.makeText(context, "Erro copiado!", Toast.LENGTH_SHORT).show()
                        }) { Text("Copiar detalhes do erro") }
                    }
                }

                1 -> {
                    OutlinedTextField(
                        value = buscaHistorico,
                        onValueChange = { buscaHistorico = it },
                        placeholder = { Text("Buscar no histórico...") },
                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("todos" to "Todos", "video" to "Vídeo", "audio" to "Música").forEach { (id, rotulo) ->
                            FilterChip(
                                selected = filtroTipo == id,
                                onClick = { filtroTipo = id },
                                label = { Text(rotulo) }
                            )
                        }
                    }
                    PermissaoHistorico { historico = listarHistorico(context, prefs) }
                    val filtrados = historico.filter { item ->
                        val bateTipo = filtroTipo == "todos" || item.tipo == filtroTipo
                        val bateBusca = buscaHistorico.isBlank() ||
                            item.nome.contains(buscaHistorico, true) ||
                            item.formato.contains(buscaHistorico, true)
                        bateTipo && bateBusca
                    }
                    if (filtroTipo == "audio") {
                        AreaMusica(
                            itens = filtrados,
                            modifier = Modifier.weight(1f),
                            tocar = { caminhos, indice -> PlayerActivity.abrir(context, caminhos, indice, true) },
                            enviar = { compartilharArquivo(context, it.arquivo) },
                            buscarInfo = { paraBuscar.add(it.arquivo) }
                        )
                    } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filtrados, key = { it.caminho }) { item ->
                            Card(
                                onClick = {
                                    val fila = filtrados.filter { it.tipo == item.tipo }
                                    PlayerActivity.abrir(context, fila.map { it.caminho }, fila.indexOf(item), item.tipo == "audio")
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Miniatura(
                                        url = item.thumbnailUrl,
                                        arquivo = item.arquivo,
                                        modifier = Modifier
                                            .size(width = 84.dp, height = 52.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.nome, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                                        Text(
                                            "${item.formato} · ${formatarTamanho(item.tamanhoBytes)}\n${item.pasta}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Row {
                                            TextButton(onClick = { abrirArquivo(context, item.arquivo) }) { Text("Abrir") }
                                            TextButton(onClick = { compartilharArquivo(context, item.arquivo) }) { Text("Enviar") }
                                            TextButton(onClick = {
                                                if (item.arquivo.delete()) historico = listarHistorico(context, prefs)
                                                else Toast.makeText(context, "O Android não deixou apagar. Apaga pelo app de arquivos.", Toast.LENGTH_LONG).show()
                                            }) { Text("Apagar", color = MaterialTheme.colorScheme.error) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    }
                }

                2 -> {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        item { PainelAtualizacoes() }
                        item {
                            Text("Motor yt-dlp", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Última verificação: ${config.ultimaAtualizacaoYtdlp}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("stable" to "Stable", "nightly" to "Nightly").forEach { (id, rot) ->
                                    FilterChip(
                                        selected = config.canalYtdlp == id,
                                        onClick = { onConfigChange(config.copy(canalYtdlp = id)) },
                                        label = { Text(rot) }
                                    )
                                }
                            }
                            Button(
                                enabled = !atualizandoMotor,
                                onClick = {
                                    atualizandoMotor = true
                                    scope.launch(Dispatchers.IO) {
                                        val res = runCatching {
                                            EletrodownEngine.atualizarYtdlpManual(context, config.canalYtdlp)
                                        }.getOrElse { "ERRO" }
                                        val agora = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date())
                                        withContext(Dispatchers.Main) {
                                            atualizandoMotor = false
                                            onConfigChange(config.copy(ultimaAtualizacaoYtdlp = "$agora ($res)"))
                                            Toast.makeText(context, "yt-dlp: $res", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (atualizandoMotor) "Atualizando..." else "Atualizar yt-dlp agora")
                            }
                        }
                        item {
                            Text("Pastas de saída", style = MaterialTheme.typography.titleMedium)
                            OutlinedTextField(
                                value = config.pastaVideo,
                                onValueChange = { onConfigChange(config.copy(pastaVideo = it)) },
                                label = { Text("Pasta de vídeos") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = config.pastaAudio,
                                onValueChange = { onConfigChange(config.copy(pastaAudio = it)) },
                                label = { Text("Pasta de áudios") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Criar subpasta por playlist")
                                Switch(
                                    checked = config.subpastaPorPlaylist,
                                    onCheckedChange = { onConfigChange(config.copy(subpastaPorPlaylist = it)) }
                                )
                            }
                        }
                        item {
                            Text("Tema e cor", style = MaterialTheme.typography.titleMedium)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(TemaApp.entries) { t ->
                                    FilterChip(
                                        selected = config.tema == t,
                                        onClick = { onConfigChange(config.copy(tema = t)) },
                                        label = { Text(t.rotulo) }
                                    )
                                }
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(EstiloDestaque.entries) { d ->
                                    FilterChip(
                                        selected = config.destaque == d,
                                        onClick = { onConfigChange(config.copy(destaque = d)) },
                                        label = { Text(d.rotulo) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (mostrarModal) {
        ModalBottomSheet(onDismissRequest = { mostrarModal = false }) {
            var aba by remember { mutableStateOf("video") }
            var formato by remember { mutableStateOf(config.formatoVideoPadrao) }
            var qualidade by remember { mutableStateOf(config.qualidadeVideoPadrao) }
            var embedCover by remember { mutableStateOf(config.incorporarCapaPadrao) }
            var embedMeta by remember { mutableStateOf(config.gravarMetadadosPadrao) }
            var artista by remember { mutableStateOf(infoMidia?.autor.orEmpty()) }
            var album by remember { mutableStateOf("") }
            var selecionados by remember(infoMidia) {
                mutableStateOf(infoMidia?.itensPlaylist?.map { it.indice }?.toSet() ?: emptySet())
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (infoMidia?.thumbnailUrl != null) {
                    AsyncImage(
                        model = infoMidia?.thumbnailUrl,
                        contentDescription = infoMidia?.titulo,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                }
                Text(
                    if (carregandoInfo) "Buscando thumbnail e detalhes..." else infoMidia?.titulo.orEmpty(),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                // Seletor de itens de playlist
                val itens = infoMidia?.itensPlaylist.orEmpty()
                if (itens.isNotEmpty()) {
                    Text("Playlist (${selecionados.size}/${itens.size} selecionados)", style = MaterialTheme.typography.labelLarge)
                    LazyColumn(modifier = Modifier.heightIn(max = 150.dp)) {
                        items(itens, key = { it.indice }) { entry ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = selecionados.contains(entry.indice),
                                    onCheckedChange = { marcado ->
                                        selecionados = if (marcado) selecionados + entry.indice else selecionados - entry.indice
                                    }
                                )
                                Text(entry.titulo, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                val formatosVideo = listOf("Original", "MP4", "MKV", "WebM", "3GP")
                val resolucoesMp4 = listOf("144p", "360p", "480p", "720p", "1080p", "Original")
                val formatosAudio = listOf("MP3", "OPUS", "AAC")
                val bitratesMp3 = listOf("32k", "64k", "96k", "128k", "192k", "320k")

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = aba == "video", onClick = {
                        aba = "video"; formato = config.formatoVideoPadrao; qualidade = config.qualidadeVideoPadrao
                    }, label = { Text("Vídeo") })
                    FilterChip(selected = aba == "audio", onClick = {
                        aba = "audio"; formato = config.formatoAudioPadrao; qualidade = config.bitrateAudioPadrao
                    }, label = { Text("Áudio") })
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(if (aba == "video") formatosVideo else formatosAudio) { fmt ->
                        FilterChip(
                            selected = formato == fmt,
                            onClick = {
                                formato = fmt
                                if (fmt == "MP4") qualidade = config.qualidadeVideoPadrao
                                if (fmt == "MP3") qualidade = config.bitrateAudioPadrao
                            },
                            label = { Text(fmt) }
                        )
                    }
                }

                if (aba == "video" && formato == "MP4") {
                    Text("Resolução:", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(resolucoesMp4) { res ->
                            FilterChip(selected = qualidade == res, onClick = { qualidade = res }, label = { Text(res) })
                        }
                    }
                }

                if (aba == "audio" && formato == "MP3") {
                    Text("Taxa de bits (MP3):", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(bitratesMp3) { br ->
                            FilterChip(selected = qualidade == br, onClick = { qualidade = br }, label = { Text(br) })
                        }
                    }
                }

                if (aba == "audio") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Incorporar capa (thumbnail)")
                        Switch(checked = embedCover, onCheckedChange = { embedCover = it })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Gravar metadados (ID3)")
                        Switch(checked = embedMeta, onCheckedChange = { embedMeta = it })
                    }
                    if (embedMeta) {
                        OutlinedTextField(value = artista, onValueChange = { artista = it }, label = { Text("Artista") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = album, onValueChange = { album = it }, label = { Text("Álbum") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                }

                infoMidia?.let { info ->
                    val bytes = EletrodownEngine.estimarTamanho(info, aba, formato, qualidade, selecionados)
                    Text(
                        if (bytes != null) "Tamanho estimado: ~${formatarTamanho(bytes)}"
                        else "Tamanho estimado: indisponível",
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                Button(
                    onClick = {
                        mostrarModal = false
                        iniciarDownload(
                            OpcaoDownload(
                                tipo = aba,
                                formato = formato,
                                qualidade = qualidade,
                                incorporarCapa = embedCover,
                                gravarMetadados = embedMeta,
                                artistaPersonalizado = artista,
                                albumPersonalizado = album,
                                itensPlaylist = selecionados.sorted(),
                                criarSubpastaPlaylist = config.subpastaPorPlaylist
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Confirmar e baixar") }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

private fun InfoMidia.authorOrEmpty(): String = this.autor

private fun formatarTamanho(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024) String.format(Locale.ROOT, "%.2f GB", mb / 1024.0)
    else String.format(Locale.ROOT, "%.1f MB", mb)
}

private fun listarHistorico(context: Context, prefs: EletrodownPreferences): List<RegistroHistorico> {
    val pastas = listOf(
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Eletrodown"),
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Eletrodown"),
        File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "Eletrodown"),
        File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "Eletrodown")
    )
    val config = prefs.carregar()
    val raiz = Environment.getExternalStorageDirectory()
    // Pasta em branco ou uma pasta geral inteira não entra na busca
    val escolhidas = listOf(config.pastaVideo, config.pastaAudio)
        .filter { it.trim('/', ' ').contains('/') }
        .map { File(raiz, it) }
    val midias = setOf("mp3", "opus", "m4a", "aac", "ogg", "mp4", "mkv", "webm", "3gp", "mov", "flv")
    return (escolhidas + pastas)
        .flatMap { it.walkTopDown().toList() }
        .filter { it.isFile && it.extension.lowercase(Locale.ROOT) in midias }
        .distinctBy { it.name to it.length() }
        .sortedByDescending { it.lastModified() }
        .map { arq ->
            val ext = arq.extension.uppercase(Locale.ROOT)
            val isAudio = ext in setOf("MP3", "OPUS", "M4A", "AAC", "OGG")
            val (thumb, autor) = prefs.lerMetaArquivo(arq.name)
            RegistroHistorico(
                caminho = arq.absolutePath,
                nome = arq.name,
                tipo = if (isAudio) "audio" else "video",
                formato = ext.ifBlank { "ARQ" },
                tamanhoBytes = arq.length(),
                modificadoEm = arq.lastModified(),
                thumbnailUrl = thumb,
                autor = autor,
                pasta = arq.parentFile?.absolutePath.orEmpty().removePrefix("${raiz.absolutePath}/")
            )
        }
}

private fun abrirArquivo(context: Context, arquivo: File) {
    runCatching {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", arquivo)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "*/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Abrir com"))
    }.onFailure {
        Toast.makeText(context, "Não foi possível abrir o arquivo.", Toast.LENGTH_SHORT).show()
    }
}

private fun compartilharArquivo(context: Context, arquivo: File) {
    runCatching {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", arquivo)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "*/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Compartilhar"))
    }.onFailure {
        Toast.makeText(context, "Não foi possível compartilhar.", Toast.LENGTH_SHORT).show()
    }
}