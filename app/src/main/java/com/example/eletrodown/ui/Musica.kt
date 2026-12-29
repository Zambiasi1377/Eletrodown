package com.example.eletrodown.ui

import android.media.MediaMetadataRetriever
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.eletrodown.data.RegistroHistorico
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class Faixa(val item: RegistroHistorico, val titulo: String, val artista: String, val album: String)

private fun lerFaixa(item: RegistroHistorico): Faixa {
    val leitor = MediaMetadataRetriever()
    var titulo: String? = null
    var artista: String? = null
    var album: String? = null
    try {
        leitor.setDataSource(item.caminho)
        titulo = leitor.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
        artista = leitor.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
        album = leitor.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
    } catch (_: Exception) {
        // Sem informações: usa o nome do arquivo
    } finally {
        leitor.release()
    }
    return Faixa(
        item,
        titulo?.ifBlank { null } ?: item.arquivo.nameWithoutExtension,
        artista?.ifBlank { null } ?: "Artista desconhecido",
        album?.ifBlank { null } ?: "Álbum desconhecido"
    )
}

@Composable
fun AreaMusica(
    itens: List<RegistroHistorico>,
    modifier: Modifier,
    tocar: (List<String>, Int) -> Unit,
    enviar: (RegistroHistorico) -> Unit,
    buscarInfo: (RegistroHistorico) -> Unit
) {
    var aba by remember { mutableIntStateOf(0) }
    var grupo by remember { mutableStateOf<String?>(null) }
    val faixas by produceState(emptyList<Faixa>(), itens) {
        value = withContext(Dispatchers.IO) {
            itens.map { lerFaixa(it) }.sortedBy { it.titulo.lowercase() }
        }
    }

    Column(modifier) {
        TabRow(selectedTabIndex = aba) {
            listOf("Músicas", "Álbuns", "Artistas").forEachIndexed { i, nome ->
                Tab(selected = aba == i, onClick = { aba = i; grupo = null }, text = { Text(nome) })
            }
        }

        val chave: (Faixa) -> String = { if (aba == 1) it.album else it.artista }
        val escolhido = grupo

        if (aba != 0 && escolhido == null) {
            val grupos = faixas.groupBy(chave).toList().sortedBy { it.first.lowercase() }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(grupos, key = { it.first }) { (nome, lista) ->
                    Linha(lista.first(), nome, "${lista.size} música(s)", aoTocar = { grupo = nome })
                }
            }
        } else {
            val lista = if (aba == 0) faixas else faixas.filter { chave(it) == escolhido }
            if (aba != 0) {
                TextButton(onClick = { grupo = null }) { Text("← $escolhido") }
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(lista, key = { it.item.caminho }) { faixa ->
                    Linha(
                        faixa, faixa.titulo, faixa.artista,
                        aoTocar = { tocar(lista.map { it.item.caminho }, lista.indexOf(faixa)) },
                        aoEnviar = { enviar(faixa.item) },
                        aoBuscar = if (faixa.item.arquivo.extension.equals("mp3", true)) {
                            { buscarInfo(faixa.item) }
                        } else null
                    )
                }
            }
        }
    }
}

@Composable
private fun Linha(
    faixa: Faixa,
    titulo: String,
    subtitulo: String,
    aoTocar: () -> Unit,
    aoEnviar: (() -> Unit)? = null,
    aoBuscar: (() -> Unit)? = null
) {
    Card(onClick = aoTocar, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Miniatura(
                url = faixa.item.thumbnailUrl,
                arquivo = faixa.item.arquivo,
                modifier = Modifier.size(52.dp).clip(RoundedCornerShape(8.dp))
            )
            Column(Modifier.weight(1f)) {
                Text(titulo, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                Text(subtitulo, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
            Column(horizontalAlignment = Alignment.End) {
                aoBuscar?.let { TextButton(onClick = it) { Text("Buscar info") } }
                aoEnviar?.let { TextButton(onClick = it) { Text("Enviar") } }
            }
        }
    }
}
