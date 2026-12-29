package com.example.eletrodown.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/** Pede acesso a músicas e vídeos para o histórico ver arquivos de instalações anteriores. */
@Composable
fun PermissaoHistorico(aoConceder: () -> Unit) {
    val context = LocalContext.current
    val permissoes = remember {
        if (Build.VERSION.SDK_INT >= 33) {
            arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_VIDEO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }
    var concedida by remember {
        mutableStateOf(permissoes.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        })
    }
    val pedido = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { resposta ->
        concedida = resposta.isNotEmpty() && resposta.values.all { it }
        aoConceder()
    }

    // Ao abrir o histórico, pede a autorização ou só atualiza a lista
    LaunchedEffect(Unit) {
        if (concedida) aoConceder() else pedido.launch(permissoes)
    }

    if (!concedida) {
        OutlinedButton(onClick = { pedido.launch(permissoes) }, modifier = Modifier.fillMaxWidth()) {
            Text("Mostrar arquivos baixados antes")
        }
    }
}
