package com.example.eletrodown.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

enum class TemaApp(val codigo: String, val rotulo: String) {
    SISTEMA("sistema", "Sistema"),
    ESCURO("escuro", "Escuro"),
    CLARO("claro", "Claro")
}

enum class EstiloDestaque(val codigo: String, val rotulo: String) {
    ELETRICO("eletrico", "Elétrico"),
    AMBAR("ambar", "Âmbar"),
    ESMERALDA("esmeralda", "Esmeralda"),
    DINAMICO("dinamico", "Dinâmico")
}

@Composable
fun EletrodownTheme(
    tema: TemaApp = TemaApp.ESCURO,
    destaque: EstiloDestaque = EstiloDestaque.ELETRICO,
    content: @Composable () -> Unit
) {
    val escuro = when (tema) {
        TemaApp.SISTEMA -> isSystemInDarkTheme()
        TemaApp.ESCURO -> true
        TemaApp.CLARO -> false
    }

    val colorScheme = when {
        destaque == EstiloDestaque.DINAMICO && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (escuro) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        escuro -> {
            val (primary, onPrimary) = when (destaque) {
                EstiloDestaque.AMBAR -> AmberDark to AmberDarkOn
                EstiloDestaque.ESMERALDA -> EmeraldDark to EmeraldDarkOn
                else -> ElectricDark to ElectricDarkOn
            }
            darkColorScheme(
                primary = primary,
                onPrimary = onPrimary,
                primaryContainer = primary.copy(alpha = 0.16f),
                onPrimaryContainer = primary,
                background = DarkCanvas,
                onBackground = DarkInk,
                surface = DarkSurface,
                onSurface = DarkInk,
                surfaceVariant = DarkSurfaceElevated,
                onSurfaceVariant = DarkInkMuted,
                outline = DarkOutline,
                error = DangerDark
            )
        }
        else -> {
            val (primary, onPrimary) = when (destaque) {
                EstiloDestaque.AMBAR -> AmberLight to AmberLightOn
                EstiloDestaque.ESMERALDA -> EmeraldLight to EmeraldLightOn
                else -> ElectricLight to ElectricLightOn
            }
            lightColorScheme(
                primary = primary,
                onPrimary = onPrimary,
                primaryContainer = primary.copy(alpha = 0.12f),
                onPrimaryContainer = primary,
                background = LightCanvas,
                onBackground = LightInk,
                surface = LightSurface,
                onSurface = LightInk,
                surfaceVariant = LightSurfaceElevated,
                onSurfaceVariant = LightInkMuted,
                outline = LightOutline,
                error = DangerLight
            )
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}