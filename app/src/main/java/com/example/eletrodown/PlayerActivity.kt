package com.example.eletrodown

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import java.io.File

/** Reprodutor de vídeo e música dentro do app. */
class PlayerActivity : ComponentActivity() {
    private var player: ExoPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val caminhos = intent.getStringArrayExtra(CAMINHOS).orEmpty()
        if (caminhos.isEmpty()) {
            finish()
            return
        }
        val audio = intent.getBooleanExtra(AUDIO, false)

        val tela = PlayerView(this).apply {
            setBackgroundColor(Color.BLACK)
            if (audio) {
                // Em música os controles ficam sempre visíveis
                controllerShowTimeoutMs = 0
                controllerHideOnTouch = false
            }
        }
        val titulo = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 16f
            setPadding(48, 96, 48, 24)
            maxLines = 2
        }
        setContentView(FrameLayout(this).apply {
            addView(tela)
            addView(titulo, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
        })

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }

        fun nome(indice: Int) = File(caminhos.getOrElse(indice) { "" }).nameWithoutExtension
        val inicio = intent.getIntExtra(INDICE, 0).coerceIn(0, caminhos.lastIndex)

        player = ExoPlayer.Builder(this).build().also { p ->
            tela.player = p
            p.addListener(object : Player.Listener {
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    titulo.text = nome(p.currentMediaItemIndex)
                }

                override fun onPlayerError(error: PlaybackException) {
                    Toast.makeText(this@PlayerActivity, "Não deu para tocar este arquivo.", Toast.LENGTH_LONG).show()
                }
            })
            p.setMediaItems(caminhos.map { MediaItem.fromUri(Uri.fromFile(File(it))) }, inicio, 0L)
            titulo.text = nome(inicio)
            p.prepare()
            p.play()
        }
    }

    // Segundo plano fica para a etapa 4: por enquanto pausa ao sair
    override fun onStop() {
        super.onStop()
        player?.pause()
    }

    override fun onDestroy() {
        player?.release()
        player = null
        super.onDestroy()
    }

    companion object {
        private const val CAMINHOS = "caminhos"
        private const val INDICE = "indice"
        private const val AUDIO = "audio"

        fun abrir(context: Context, caminhos: List<String>, indice: Int, audio: Boolean) {
            context.startActivity(
                Intent(context, PlayerActivity::class.java)
                    .putExtra(CAMINHOS, caminhos.toTypedArray())
                    .putExtra(INDICE, indice)
                    .putExtra(AUDIO, audio)
            )
        }
    }
}
