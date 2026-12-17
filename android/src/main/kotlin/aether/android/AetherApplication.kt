package aether.android

import aether.android.mirror.MediaMuter
import aether.android.remote.RemoteSession
import aether.android.update.ReleaseInfo
import aether.android.update.SemVer
import aether.android.update.UpdateChecker
import aether.android.update.UpdateDownloads
import aether.android.update.UpdateInstaller
import aether.core.Aether
import aether.core.DiscoveryClient
import aether.core.ReceiverInfo
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AetherApplication : Application() {
    val updateInstaller by lazy { UpdateInstaller(this) }
    val updateDownloads by lazy { UpdateDownloads(this, updateInstaller) }
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _update = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val update: StateFlow<UpdateUiState> = _update.asStateFlow()
    private var checkedAt = 0L

    private val _receivers = MutableStateFlow<List<ReceiverInfo>>(emptyList())
    val receivers: StateFlow<List<ReceiverInfo>> = _receivers.asStateFlow()
    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val prefs by lazy { getSharedPreferences("aether", Context.MODE_PRIVATE) }

    override fun onCreate() {
        super.onCreate()
        createChannels()
        updateDownloads.restore()
        MediaMuter.restoreIfLeft(this)
    }

    /** Nome do celular mostrado no PC. */
    val deviceName: String
        get() = runCatching { Settings.Global.getString(contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: "${Build.MANUFACTURER} ${Build.MODEL}".trim()

    /** Identidade estável do celular, usada no pareamento do controle remoto. */
    val deviceId: String by lazy {
        prefs.getString("deviceId", null) ?: java.util.UUID.randomUUID().toString().also { prefs.edit().putString("deviceId", it).apply() }
    }

    /** Controle remoto do PC (uma conexão por vez). */
    val remote by lazy { RemoteSession(deviceName, deviceId, BuildConfig.VERSION_NAME) }

    /** PCs adicionados pelo IP (quando a descoberta automática não alcança). */
    var manualHosts: Set<String>
        get() = prefs.getStringSet("manualHosts", emptySet()).orEmpty()
        set(v) = prefs.edit().putStringSet("manualHosts", v).apply()

    var lastReceiverId: String?
        get() = prefs.getString("lastReceiver", null)
        set(v) = prefs.edit().putString("lastReceiver", v).apply()

    fun addManualHost(host: String) {
        manualHosts = manualHosts + host.trim()
        scan()
    }

    fun removeManualHost(host: String) {
        manualHosts = manualHosts - host
        _receivers.value = _receivers.value.filterNot { it.id == "manual:$host" }
    }

    /** Procura PCs com o Aether aberto na rede local. */
    fun scan() {
        if (_scanning.value) return
        _scanning.value = true
        appScope.launch {
            val found = withContext(Dispatchers.IO) {
                val wifi = applicationContext.getSystemService(WifiManager::class.java)
                val lock = runCatching { wifi.createMulticastLock("aether:discovery").apply { setReferenceCounted(false); acquire() } }.getOrNull()
                try {
                    runCatching { DiscoveryClient.scan(1800) }.getOrDefault(emptyList())
                } finally {
                    runCatching { lock?.release() }
                }
            }
            val foundHosts = found.map { it.host }.toSet()
            val manual = manualHosts.filter { it !in foundHosts }.map { ReceiverInfo("manual:$it", it, it, Aether.TCP_PORT, "") }
            _receivers.value = found + manual
            _scanning.value = false
        }
    }

    /** Abre o instalador da atualização baixada. */
    fun installUpdate(apk: java.io.File) {
        updateInstaller.install(apk)
    }

    /**
     * Procura versão nova no GitHub. [silent] = checagem automática ao abrir o app: não mostra
     * "verificando" nem erro (sem internet fica quieto) e roda no máximo a cada 6 horas.
     */
    fun checkForUpdates(silent: Boolean = false) {
        if (_update.value is UpdateUiState.Checking) return
        val now = System.currentTimeMillis()
        if (silent && (now - checkedAt < 6 * 3600_000L || _update.value is UpdateUiState.Available)) return
        checkedAt = now
        appScope.launch {
            if (!silent) _update.value = UpdateUiState.Checking
            val current = SemVer.parse(BuildConfig.VERSION_NAME)
            val latest = withContext(Dispatchers.IO) { runCatching { UpdateChecker.latest() }.getOrNull() }
            _update.value = when {
                latest != null && current != null && latest.version > current -> UpdateUiState.Available(latest)
                silent -> UpdateUiState.Idle
                latest == null -> UpdateUiState.Failed
                else -> UpdateUiState.UpToDate
            }
        }
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_MIRROR, "Espelhamento", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Mostra que a tela está sendo enviada para o PC"
            setShowBadge(false)
        })
    }

    companion object {
        const val CHANNEL_MIRROR = "mirror"
    }
}

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data object UpToDate : UpdateUiState
    data object Failed : UpdateUiState
    data class Available(val release: ReleaseInfo) : UpdateUiState
}

val Context.aether: AetherApplication get() = applicationContext as AetherApplication
