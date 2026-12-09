package aether.desktop.dlna

import aether.core.Aether
import aether.core.LocalAddresses
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketException
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * SSDP: anuncia o receptor na rede (NOTIFY) e responde às buscas (M-SEARCH) dos apps.
 * É assim que o PC aparece na lista de "Transmitir para" dos apps compatíveis com DLNA.
 */
class Ssdp(
    private val udn: String,
    private val httpPort: () -> Int,
    private val serverHeader: String,
    private val log: (String) -> Unit,
) {
    private val group = InetAddress.getByName(GROUP)
    @Volatile private var socket: MulticastSocket? = null
    @Volatile private var running = false

    /** Pares (NT, USN) anunciados. */
    private val targets: List<Pair<String, String>> = buildList {
        add("upnp:rootdevice" to "$udn::upnp:rootdevice")
        add(udn to udn)
        add(Upnp.DEVICE_TYPE to "$udn::${Upnp.DEVICE_TYPE}")
        Upnp.SERVICES.forEach { add(it.type to "$udn::${it.type}") }
    }

    fun start() {
        val s = MulticastSocket(null).apply {
            reuseAddress = true
            bind(InetSocketAddress(Aether.SSDP_PORT))
        }
        var joined = 0
        interfaces().forEach { nif ->
            runCatching { s.joinGroup(InetSocketAddress(group, 0), nif); joined++ }
        }
        if (joined == 0) runCatching { s.joinGroup(InetSocketAddress(group, 0), null) }
        socket = s
        running = true
        Thread(::listen, "aether-ssdp").apply { isDaemon = true }.start()
        Thread(::announceLoop, "aether-ssdp-notify").apply { isDaemon = true }.start()
    }

    fun stop() {
        if (!running) return
        running = false
        runCatching { notifyAll(alive = false) }
        socket?.close()
        socket = null
    }

    private fun listen() {
        val s = socket ?: return
        val buf = ByteArray(2048)
        while (running) {
            try {
                val p = DatagramPacket(buf, buf.size)
                s.receive(p)
                val text = String(p.data, 0, p.length, Charsets.UTF_8)
                if (!text.startsWith("M-SEARCH", ignoreCase = true)) continue
                val headers = parseHeaders(text)
                if (headers["man"]?.trim('"') != "ssdp:discover") continue
                val st = headers["st"]?.trim() ?: continue
                val matches = if (st == "ssdp:all") targets else targets.filter { it.first.equals(st, ignoreCase = true) }
                if (matches.isEmpty()) continue
                val local = LocalAddresses.bestFor(p.address) ?: continue
                val location = location(local)
                matches.forEach { (nt, usn) ->
                    val msg = buildString {
                        append("HTTP/1.1 200 OK\r\n")
                        append("CACHE-CONTROL: max-age=$MAX_AGE\r\n")
                        append("DATE: ").append(httpDate()).append("\r\n")
                        append("EXT:\r\n")
                        append("LOCATION: ").append(location).append("\r\n")
                        append("SERVER: ").append(serverHeader).append("\r\n")
                        append("ST: ").append(nt).append("\r\n")
                        append("USN: ").append(usn).append("\r\n")
                        append("\r\n")
                    }.toByteArray(Charsets.UTF_8)
                    s.send(DatagramPacket(msg, msg.size, p.socketAddress))
                }
            } catch (_: SocketException) {
                if (!running) break
            } catch (_: Exception) {
                // pacote inválido: ignora
            }
        }
    }

    private fun announceLoop() {
        // Três anúncios seguidos ao abrir (UDP pode perder pacotes) e depois um por minuto.
        var round = 0
        while (running) {
            runCatching { notifyAll(alive = true) }.onFailure { if (round == 0) log("SSDP: não foi possível anunciar (${it.message})") }
            round++
            try {
                Thread.sleep(if (round < 3) 2_000 else 60_000)
            } catch (_: InterruptedException) {
                break
            }
        }
    }

    /** Envia NOTIFY (alive/byebye) em cada rede local, a partir do endereço dela. */
    private fun notifyAll(alive: Boolean) {
        LocalAddresses.ipv4().forEach { entry ->
            runCatching {
                MulticastSocket(InetSocketAddress(entry.address, 0)).use { out ->
                    out.timeToLive = 4
                    repeat(2) {
                        targets.forEach { (nt, usn) ->
                            val msg = buildString {
                                append("NOTIFY * HTTP/1.1\r\n")
                                append("HOST: $GROUP:${Aether.SSDP_PORT}\r\n")
                                append("NT: ").append(nt).append("\r\n")
                                append("NTS: ").append(if (alive) "ssdp:alive" else "ssdp:byebye").append("\r\n")
                                append("USN: ").append(usn).append("\r\n")
                                if (alive) {
                                    append("CACHE-CONTROL: max-age=$MAX_AGE\r\n")
                                    append("LOCATION: ").append(location(entry.address)).append("\r\n")
                                    append("SERVER: ").append(serverHeader).append("\r\n")
                                }
                                append("\r\n")
                            }.toByteArray(Charsets.UTF_8)
                            out.send(DatagramPacket(msg, msg.size, group, Aether.SSDP_PORT))
                        }
                    }
                }
            }
        }
    }

    private fun location(addr: InetAddress) = "http://${addr.hostAddress}:${httpPort()}/description.xml"

    private fun interfaces(): List<NetworkInterface> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().filter {
            runCatching { it.isUp && !it.isLoopback && it.supportsMulticast() && it.inetAddresses.toList().any { a -> a is java.net.Inet4Address } }.getOrDefault(false)
        }
    }.getOrDefault(emptyList())

    companion object {
        const val GROUP = "239.255.255.250"
        const val MAX_AGE = 1800

        fun parseHeaders(text: String): Map<String, String> =
            text.split("\r\n", "\n").drop(1).filter { ':' in it }
                .associate { it.substringBefore(':').trim().lowercase() to it.substringAfter(':').trim() }

        fun httpDate(): String =
            DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US).format(ZonedDateTime.now(ZoneOffset.UTC))
    }
}
