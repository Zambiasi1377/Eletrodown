package com.example.eletrodown.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Acrescenta uma linha; o progresso atualiza a mesma linha em vez de repetir. */
fun MutableList<String>.registrar(linha: String) {
    val texto = linha.trim()
    if (texto.isEmpty()) return
    fun ehProgresso(s: String) = s.startsWith("[download]") && s.contains("%")
    if (ehProgresso(texto) && lastOrNull()?.let { ehProgresso(it) } == true) {
        this[lastIndex] = texto
    } else {
        add(texto)
    }
    // Limite para não pesar na memória do celular
    while (size > 200) removeAt(0)
}

@Composable
fun PainelDetalhes(linhas: List<String>) {
    var aberto by remember { mutableStateOf(false) }
    if (linhas.isEmpty()) return

    TextButton(onClick = { aberto = !aberto }) {
        Text(if (aberto) "Ocultar detalhes" else "Mostrar detalhes")
    }
    if (!aberto) return

    val estado = rememberLazyListState()
    LaunchedEffect(linhas.size, linhas.lastOrNull()) {
        if (linhas.isNotEmpty()) estado.scrollToItem(linhas.lastIndex)
    }
    Surface(
        color = Color(0xFF101010),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth().height(200.dp)
    ) {
        LazyColumn(state = estado, modifier = Modifier.padding(8.dp)) {
            items(linhas.size) { i ->
                Text(
                    linhas[i],
                    color = Color(0xFF7CFC8A),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }
        }
    }
}
