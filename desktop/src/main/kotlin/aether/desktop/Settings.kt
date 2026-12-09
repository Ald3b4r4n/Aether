package aether.desktop

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.net.InetAddress
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.prefs.Preferences

/** Preferências do PC (registro do Windows, via java.util.prefs). */
class DesktopSettings {
    private val prefs = Preferences.userRoot().node("io/github/ald3b4r4n/aether")

    /** Identidade estável do receptor (descoberta e UDN do DLNA). */
    val deviceId: String = prefs.get("deviceId", null) ?: UUID.randomUUID().toString().also { prefs.put("deviceId", it); prefs.flush() }

    var receiverName: String
        get() = prefs.get("receiverName", null)?.takeIf { it.isNotBlank() } ?: defaultName()
        set(v) {
            prefs.put("receiverName", v.trim().take(60))
            prefs.flush()
        }

    var dlnaEnabled: Boolean
        get() = prefs.getBoolean("dlnaEnabled", true)
        set(v) { prefs.putBoolean("dlnaEnabled", v); prefs.flush() }

    var trayHintShown: Boolean
        get() = prefs.getBoolean("trayHintShown", false)
        set(v) { prefs.putBoolean("trayHintShown", v); prefs.flush() }

    private fun defaultName(): String {
        val host = runCatching { InetAddress.getLocalHost().hostName }.getOrNull()?.substringBefore('.')?.takeIf { it.isNotBlank() }
            ?: System.getenv("COMPUTERNAME") ?: "PC"
        return "Aether ($host)"
    }
}

data class LogEntry(val time: String, val text: String)

/** Últimos acontecimentos, mostrados na tela principal. */
class EventLog {
    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries: StateFlow<List<LogEntry>> = _entries.asStateFlow()
    private val fmt = DateTimeFormatter.ofPattern("HH:mm:ss")

    fun add(text: String) {
        _entries.update { (listOf(LogEntry(LocalTime.now().format(fmt), text)) + it).take(80) }
    }
}
