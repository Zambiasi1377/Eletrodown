package com.example.eletrodown.ui

import android.app.Activity
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.eletrodown.data.InfoFaixa
import com.example.eletrodown.data.InfoOnline
import com.example.eletrodown.engine.EditorTags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun BuscarInfoDialog(arquivo: File, aoFechar: () -> Unit, aoSalvar: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var termo by remember { mutableStateOf(InfoOnline.limparTitulo(arquivo.nameWithoutExtension)) }
    var opcoes by remember { mutableStateOf<List<InfoFaixa>>(emptyList()) }
    var artista by remember { mutableStateOf("") }
    var titulo by remember { mutableStateOf("") }
    var album by remember { mutableStateOf("") }
    var escolhida by remember { mutableStateOf<InfoFaixa?>(null) }
    var mensagem by remember { mutableStateOf("") }
    var ocupado by remember { mutableStateOf(false) }
    var pendente by remember { mutableStateOf<Pair<File, InfoFaixa>?>(null) }

    fun buscar() {
        ocupado = true
        mensagem = "Procurando..."
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { InfoOnline.buscar(termo) } }
            ocupado = false
            r.onSuccess {
                opcoes = it
                mensagem = if (it.isEmpty()) "Nada encontrado. Ajusta o texto ou preenche à mão." else "Toca na opção certa."
            }.onFailure { mensagem = it.message ?: "Não deu para buscar." }
        }
    }

    val permissao = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { resposta ->
        val p = pendente
        if (resposta.resultCode == Activity.RESULT_OK && p != null) {
            scope.launch {
                val r = withContext(Dispatchers.IO) {
                    runCatching { EditorTags.gravar(context, arquivo, p.first, p.second) }
                }
                ocupado = false
                r.onSuccess { aoSalvar() }.onFailure { mensagem = "Não deu para salvar o arquivo." }
            }
        } else {
            ocupado = false
            mensagem = "Sem a permissão, o arquivo não foi alterado."
        }
    }

    fun salvar() {
        val info = InfoFaixa(
            artista.trim(), titulo.trim(), album.trim(),
            escolhida?.ano.orEmpty(), escolhida?.capaUrl.orEmpty()
        )
        ocupado = true
        mensagem = "Salvando..."
        scope.launch {
            var temp: File? = null
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val capa = if (info.capaUrl.isBlank()) null else InfoOnline.baixarCapa(info.capaUrl)
                    val t = EditorTags.preparar(context, arquivo, info, capa)
                    temp = t
                    EditorTags.gravar(context, arquivo, t, info)
                }
            }
            val erro = r.exceptionOrNull()
            val pronto = temp
            // Arquivo de uma instalação anterior: o Android pede a confirmação
            if (erro is SecurityException && pronto != null && Build.VERSION.SDK_INT >= 30) {
                val uri = EditorTags.uriDe(context, arquivo)
                if (uri != null) {
                    pendente = pronto to info
                    val pedido = MediaStore.createWriteRequest(context.contentResolver, listOf(uri))
                    permissao.launch(IntentSenderRequest.Builder(pedido.intentSender).build())
                    return@launch
                }
            }
            ocupado = false
            if (erro == null) aoSalvar() else mensagem = "Não deu para salvar o arquivo."
        }
    }

    LaunchedEffect(Unit) { buscar() }

    AlertDialog(
        onDismissRequest = { if (!ocupado) aoFechar() },
        title = { Text("Buscar info") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(arquivo.name, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(termo, { termo = it }, label = { Text("Texto da busca") })
                OutlinedButton(onClick = { buscar() }, enabled = !ocupado && termo.isNotBlank()) { Text("Buscar") }
                if (mensagem.isNotBlank()) Text(mensagem)
                opcoes.forEach { op ->
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = !ocupado) {
                            escolhida = op
                            artista = op.artista
                            titulo = op.titulo
                            album = op.album
                        },
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = escolhida == op, onClick = null)
                        AsyncImage(model = op.capaUrl, contentDescription = op.album, modifier = Modifier.size(52.dp))
                        Column {
                            Text("${op.artista} · ${op.titulo}")
                            Text("${op.album} (${op.ano})", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                OutlinedTextField(artista, { artista = it }, label = { Text("Artista") })
                OutlinedTextField(titulo, { titulo = it }, label = { Text("Título") })
                OutlinedTextField(album, { album = it }, label = { Text("Álbum") })
            }
        },
        confirmButton = {
            TextButton(
                onClick = { salvar() },
                enabled = !ocupado && artista.isNotBlank() && titulo.isNotBlank()
            ) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = aoFechar, enabled = !ocupado) { Text("Pular") } }
    )
}
