package aether.android.mirror

import aether.android.AetherApplication
import aether.android.BuildConfig
import aether.android.MainActivity
import aether.android.R
import aether.android.aether
import aether.core.Frame
import aether.core.FrameType
import aether.core.FrameWriter
import aether.core.Hello
import aether.core.SessionMode
import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Display
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Serviço em primeiro plano do espelhamento: o Android exige a notificação enquanto a tela é
 * capturada. Conecta no PC, manda HELLO e depois o vídeo e o áudio codificados.
 */
class MirrorService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "aether-mirror") }
    private var projection: MediaProjection? = null
    private var socket: Socket? = null
    private var sender: FrameSender? = null
    private var writer: FrameWriter? = null
    private var video: ScreenEncoder? = null
    private var audio: AudioCapture? = null
    private var pinger: java.util.concurrent.ScheduledExecutorService? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var displayListener: DisplayManager.DisplayListener? = null
    @Volatile private var stopping = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                finish(null)
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val code = intent.getIntExtra(EXTRA_CODE, 0)
                val data = IntentCompat.getParcelableExtra(intent, EXTRA_DATA, Intent::class.java)
                val host = intent.getStringExtra(EXTRA_HOST)
                val port = intent.getIntExtra(EXTRA_PORT, 0)
                val name = intent.getStringExtra(EXTRA_NAME) ?: host.orEmpty()
                if (data == null || host == null || port == 0) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                // O Android 14+ exige o serviço em primeiro plano ANTES de pegar o MediaProjection.
                startForeground(NOTIF_ID, notification(name, "Conectando…"), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
                MirrorState.set(MirrorStatus.Connecting(name))
                val mpm = getSystemService(MediaProjectionManager::class.java)
                val p = runCatching { mpm.getMediaProjection(code, data) }.getOrNull()
                if (p == null) {
                    finish("O Android não liberou a captura da tela")
                    return START_NOT_STICKY
                }
                projection = p
                p.registerCallback(object : MediaProjection.Callback() {
                    override fun onStop() = finish(null)
                }, main)
                worker.execute { connect(p, host, port, name) }
            }
        }
        return START_NOT_STICKY
    }

    private fun connect(p: MediaProjection, host: String, port: Int, name: String) {
        try {
            val s = Socket()
            s.tcpNoDelay = true
            s.sendBufferSize = 1 shl 20
            s.connect(InetSocketAddress(host, port), 5000)
            socket = s
            val w = FrameWriter(s.getOutputStream())
            writer = w

            val (screenW, screenH) = screenSize()
            val dpi = resources.displayMetrics.densityDpi
            lateinit var encoder: ScreenEncoder
            val snd = FrameSender(w, requestKeyFrame = { encoder.requestKeyFrame() }, onError = { finish("A conexão com o PC caiu") })
            encoder = ScreenEncoder(p, dpi, snd::send)

            // Áudio só com a permissão do microfone (exigida pelo Android para capturar o som dos apps).
            val a = if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                AudioCapture(p, snd::send)
            } else {
                null
            }

            w.writeHeader()
            val (vw, vh) = ScreenEncoder.fit(screenW, screenH, 1920, 1080)
            // O HELLO sai antes dos codificadores começarem; o áudio é anunciado se a permissão existe.
            w.write(Hello(SessionMode.MIRROR, aether.deviceName, BuildConfig.VERSION_NAME, vw, vh, hasAudio = a != null, AudioCapture.SAMPLE_RATE, AudioCapture.CHANNELS).toFrame())
            snd.start()
            sender = snd
            encoder.start(screenW, screenH)
            video = encoder
            if (a != null) {
                @Suppress("MissingPermission")
                if (a.start()) audio = a
            }
            wifiLock = getSystemService(WifiManager::class.java)
                .createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "aether:mirror").apply { setReferenceCounted(false); acquire() }
            pinger = Executors.newSingleThreadScheduledExecutor().apply {
                scheduleWithFixedDelay({ sender?.send(Frame(FrameType.PING)) }, 2, 2, TimeUnit.SECONDS)
            }
            watchRotation(screenW, screenH)
            MirrorState.set(MirrorStatus.Mirroring(name, encoder.width, encoder.height, audio != null))
            update(name, if (audio != null) "Tela e áudio no PC" else "Tela no PC (sem áudio)")
        } catch (e: IOException) {
            finish("Não foi possível conectar em $host: ${e.message}")
        } catch (e: Exception) {
            finish("Falha ao iniciar o espelhamento: ${e.message}")
        }
    }

    /** Ao girar o celular, recria o vídeo na nova orientação. */
    private fun watchRotation(initialW: Int, initialH: Int) {
        val dm = getSystemService(DisplayManager::class.java)
        var landscape = initialW > initialH
        val l = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) {}
            override fun onDisplayRemoved(displayId: Int) {}
            override fun onDisplayChanged(displayId: Int) {
                if (displayId != Display.DEFAULT_DISPLAY || stopping) return
                val (w, h) = screenSize()
                if ((w > h) != landscape) {
                    landscape = w > h
                    worker.execute { runCatching { video?.restart(w, h) } }
                }
            }
        }
        dm.registerDisplayListener(l, main)
        displayListener = l
    }

    private fun screenSize(): Pair<Int, Int> {
        val wm = getSystemService(WindowManager::class.java)
        if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.maximumWindowMetrics.bounds
            return b.width() to b.height()
        }
        val p = android.graphics.Point()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealSize(p)
        return p.x to p.y
    }

    private fun finish(error: String?) {
        if (stopping) return
        stopping = true
        MirrorState.set(if (error != null) MirrorStatus.Failed(error) else MirrorStatus.Idle)
        displayListener?.let { runCatching { getSystemService(DisplayManager::class.java).unregisterDisplayListener(it) } }
        Thread({
            runCatching { pinger?.shutdownNow() }
            runCatching { audio?.stop() }
            runCatching { video?.stop() }
            runCatching { sender?.stop() }
            runCatching { writer?.write(Frame(FrameType.BYE)) }
            runCatching { socket?.close() }
            runCatching { projection?.stop() }
            runCatching { wifiLock?.release() }
            main.post {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }, "aether-mirror-stop").start()
    }

    override fun onDestroy() {
        finish(null)
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun notification(receiver: String, text: String): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, MirrorService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, AetherApplication.CHANNEL_MIRROR)
            .setSmallIcon(R.drawable.ic_stat_aether)
            .setContentTitle("Espelhando em $receiver")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Parar", stop).build())
            .build()
    }

    private fun update(receiver: String, text: String) {
        getSystemService(android.app.NotificationManager::class.java).notify(NOTIF_ID, notification(receiver, text))
    }

    companion object {
        private const val NOTIF_ID = 1
        private const val ACTION_START = "aether.mirror.START"
        private const val ACTION_STOP = "aether.mirror.STOP"
        private const val EXTRA_CODE = "code"
        private const val EXTRA_DATA = "data"
        private const val EXTRA_HOST = "host"
        private const val EXTRA_PORT = "port"
        private const val EXTRA_NAME = "name"

        fun start(context: Context, resultCode: Int, data: Intent, host: String, port: Int, name: String) {
            val i = Intent(context, MirrorService::class.java).setAction(ACTION_START)
                .putExtra(EXTRA_CODE, resultCode).putExtra(EXTRA_DATA, data)
                .putExtra(EXTRA_HOST, host).putExtra(EXTRA_PORT, port).putExtra(EXTRA_NAME, name)
            ContextCompat.startForegroundService(context, i)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, MirrorService::class.java).setAction(ACTION_STOP))
        }
    }
}
