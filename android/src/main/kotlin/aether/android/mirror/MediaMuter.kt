package aether.android.mirror

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import androidx.core.content.ContextCompat

/**
 * Som só no PC: durante o espelhamento zera o volume de MÍDIA do celular (o canal dos vídeos,
 * músicas e jogos que vão para o PC). Notificações, toque, ligações e alarmes usam outros canais
 * e continuam tocando no celular. O volume antigo fica salvo e volta ao parar, mesmo se o app
 * tiver sido fechado à força no meio (ver [restoreIfLeft]).
 *
 * O Android não deixa um app silenciar outro app específico; o canal de mídia é o mais perto
 * disso que um app comum consegue.
 */
class MediaMuter(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val prefs = context.getSharedPreferences("aether", Context.MODE_PRIVATE)
    @Volatile var active = false
        private set
    private var receiver: BroadcastReceiver? = null

    /** Silencia a mídia. Devolve false se o aparelho tem volume fixo (não dá para silenciar). */
    fun mute(): Boolean {
        if (active) return true
        if (audio.isVolumeFixed) return false
        val current = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        prefs.edit().putInt(KEY_SAVED, current).apply()
        runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0) }.onFailure {
            prefs.edit().remove(KEY_SAVED).apply()
            return false
        }
        active = true
        watchVolumeKeys()
        return true
    }

    /** Devolve o volume de mídia que estava antes do espelhamento. */
    fun restore() {
        if (!active) return
        active = false
        receiver?.let { runCatching { context.unregisterReceiver(it) } }
        receiver = null
        restoreSaved(audio, prefs)
    }

    /**
     * Se alguém subir o volume pelos botões do celular, a mídia voltaria a tocar no celular:
     * zera de novo. O volume do que toca no PC é ajustado pela notificação do espelhamento.
     */
    private fun watchVolumeKeys() {
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (!active) return
                if (i.getIntExtra(EXTRA_STREAM, -1) != AudioManager.STREAM_MUSIC) return
                if (audio.getStreamVolume(AudioManager.STREAM_MUSIC) > 0) {
                    runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0) }
                }
            }
        }
        ContextCompat.registerReceiver(context, r, IntentFilter(ACTION_VOLUME_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        receiver = r
    }

    /** Se tem mídia tocando agora (para saber se o silêncio capturado é real). */
    fun isMusicPlaying(): Boolean = audio.isMusicActive

    companion object {
        private const val KEY_SAVED = "savedMediaVolume"
        private const val KEY_ENABLED = "muteWhileMirroring"

        // Ação e extra do aviso de mudança de volume do Android (estáveis desde o Android 4).
        private const val ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
        private const val EXTRA_STREAM = "android.media.EXTRA_VOLUME_STREAM_TYPE"

        fun isEnabled(context: Context) = context.getSharedPreferences("aether", Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)

        fun setEnabled(context: Context, on: Boolean) =
            context.getSharedPreferences("aether", Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, on).apply()

        /** Ao abrir o app: devolve o volume se um espelhamento anterior terminou sem restaurar. */
        fun restoreIfLeft(context: Context) {
            if (MirrorState.status.value is MirrorStatus.Mirroring || MirrorState.status.value is MirrorStatus.Connecting) return
            restoreSaved(context.getSystemService(AudioManager::class.java), context.getSharedPreferences("aether", Context.MODE_PRIVATE))
        }

        private fun restoreSaved(audio: AudioManager, prefs: android.content.SharedPreferences) {
            val saved = prefs.getInt(KEY_SAVED, -1)
            if (saved < 0) return
            prefs.edit().remove(KEY_SAVED).apply()
            // Só devolve se ninguém mexeu depois (continua no zero que o Aether deixou).
            if (audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) {
                runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, saved, 0) }
            }
        }
    }
}
