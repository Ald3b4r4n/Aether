package aether.android

import aether.android.mirror.MirrorService
import aether.android.mirror.ReceiverClient
import aether.android.ui.AetherRoot
import aether.core.ReceiverInfo
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    /** Link recebido pelo "Compartilhar" de outro app, aguardando a escolha do PC. */
    val pendingLink = mutableStateOf<String?>(null)

    /** Android 17+: acesso à rede local negado (sem ele o PC fica invisível). */
    val localNetworkBlocked = mutableStateOf(false)

    private var mirrorTarget: ReceiverInfo? = null

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        localNetworkBlocked.value = localNetworkDenied()
        aether.scan()
    }

    /** Depois de perguntar pelo áudio, pede a autorização de captura da tela. */
    private val audioPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        askScreenCapture()
    }

    private val screenCapture = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val target = mirrorTarget ?: return@registerForActivityResult
        val data = result.data
        if (result.resultCode == RESULT_OK && data != null) {
            MirrorService.start(this, result.resultCode, data, target.host, target.port, target.name)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleShare(intent)
        setContent { AetherRoot(activity = this) }
        requestNeededPermissions()
        aether.checkForUpdates(silent = true)
    }

    override fun onStart() {
        super.onStart()
        localNetworkBlocked.value = localNetworkDenied()
        aether.scan()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    /** Espelhar a tela no PC escolhido. */
    fun startMirror(target: ReceiverInfo) {
        mirrorTarget = target
        aether.lastReceiverId = target.id
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            audioPermission.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            askScreenCapture()
        }
    }

    fun stopMirror() = MirrorService.stop(this)

    private fun askScreenCapture() {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        screenCapture.launch(mpm.createScreenCaptureIntent())
    }

    /** Envia um link para o PC tocar. Bloqueante: chamar fora da main thread. */
    fun sendLink(target: ReceiverInfo, url: String) {
        aether.lastReceiverId = target.id
        ReceiverClient.playUrl(target.host, target.port, aether.deviceName, BuildConfig.VERSION_NAME, url, null)
    }

    private fun requestNeededPermissions() {
        val wanted = buildList {
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            if (Build.VERSION.SDK_INT >= 37) add(PERMISSION_LOCAL_NETWORK)
        }.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (wanted.isNotEmpty()) permissions.launch(wanted.toTypedArray())
    }

    private fun localNetworkDenied(): Boolean =
        Build.VERSION.SDK_INT >= 37 && ContextCompat.checkSelfPermission(this, PERMISSION_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED

    fun askLocalNetwork() {
        if (Build.VERSION.SDK_INT >= 37) permissions.launch(arrayOf(PERMISSION_LOCAL_NETWORK))
    }

    private fun handleShare(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        ReceiverClient.extractUrl(intent.getStringExtra(Intent.EXTRA_TEXT))?.let { pendingLink.value = it }
    }

    companion object {
        const val PERMISSION_LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"
    }
}
