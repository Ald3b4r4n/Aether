package aether.core

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.SocketException
import java.net.SocketTimeoutException

/** Um PC com o Aether aberto, encontrado na rede. */
data class ReceiverInfo(val id: String, val name: String, val host: String, val port: Int, val version: String)

/**
 * Descoberta por broadcast UDP na porta [Aether.DISCOVERY_PORT]:
 * o celular pergunta `AETHER/1 DISCOVER` e cada PC responde `AETHER/1 HERE` com nome e porta.
 */
object DiscoveryMessages {
    const val REQUEST = "AETHER/1 DISCOVER"
    private const val REPLY = "AETHER/1 HERE"

    fun reply(id: String, name: String, port: Int, version: String): ByteArray =
        (REPLY + "\n" + String(KeyValues.encode(mapOf("id" to id, "name" to name, "port" to port.toString(), "version" to version)), Charsets.UTF_8))
            .toByteArray(Charsets.UTF_8)

    fun parseReply(data: ByteArray, length: Int, from: InetAddress): ReceiverInfo? {
        val text = String(data, 0, length, Charsets.UTF_8)
        if (!text.startsWith(REPLY)) return null
        val m = KeyValues.decode(text.substringAfter('\n', "").toByteArray(Charsets.UTF_8))
        val id = m["id"]?.takeIf { it.isNotBlank() } ?: return null
        val port = m["port"]?.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
        return ReceiverInfo(id, m["name"].orEmpty().ifBlank { "Aether" }.take(80), from.hostAddress, port, m["version"].orEmpty())
    }
}

/** Lado do PC: responde às perguntas de descoberta enquanto estiver ativo. */
class DiscoveryResponder(
    private val id: String,
    private val name: () -> String,
    private val tcpPort: Int,
    private val version: String,
) {
    @Volatile private var socket: DatagramSocket? = null

    fun start() {
        val s = DatagramSocket(null).apply {
            reuseAddress = true
            broadcast = true
            bind(InetSocketAddress(Aether.DISCOVERY_PORT))
        }
        socket = s
        Thread({
            val buf = ByteArray(512)
            while (!s.isClosed) {
                try {
                    val p = DatagramPacket(buf, buf.size)
                    s.receive(p)
                    if (String(p.data, 0, p.length, Charsets.UTF_8).trim() == DiscoveryMessages.REQUEST) {
                        val reply = DiscoveryMessages.reply(id, name(), tcpPort, version)
                        s.send(DatagramPacket(reply, reply.size, p.socketAddress))
                    }
                } catch (_: SocketException) {
                    break
                } catch (_: Exception) {
                    // pacote estranho: ignora e segue ouvindo
                }
            }
        }, "aether-discovery").apply { isDaemon = true }.start()
    }

    fun stop() {
        socket?.close()
        socket = null
    }
}

/** Lado do celular: pergunta na rede e junta as respostas. Chamada bloqueante. */
object DiscoveryClient {
    fun scan(timeoutMs: Int = 1500): List<ReceiverInfo> {
        val found = LinkedHashMap<String, ReceiverInfo>()
        DatagramSocket().use { s ->
            s.broadcast = true
            val req = DiscoveryMessages.REQUEST.toByteArray(Charsets.UTF_8)
            val targets = broadcastAddresses() + InetAddress.getByName("255.255.255.255")
            repeat(2) {
                targets.distinct().forEach { addr ->
                    runCatching { s.send(DatagramPacket(req, req.size, addr, Aether.DISCOVERY_PORT)) }
                }
            }
            val deadline = System.currentTimeMillis() + timeoutMs
            val buf = ByteArray(1024)
            while (true) {
                val left = deadline - System.currentTimeMillis()
                if (left <= 0) break
                s.soTimeout = left.toInt().coerceAtLeast(1)
                try {
                    val p = DatagramPacket(buf, buf.size)
                    s.receive(p)
                    DiscoveryMessages.parseReply(p.data, p.length, p.address)?.let { found[it.id] = it }
                } catch (_: SocketTimeoutException) {
                    break
                }
            }
        }
        return found.values.sortedBy { it.name.lowercase() }
    }

    /** Endereço de broadcast de cada rede IPv4 ativa (Wi-Fi, cabo). */
    fun broadcastAddresses(): List<InetAddress> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
            .flatMap { nif -> nif.interfaceAddresses.filter { it.address is Inet4Address }.mapNotNull { it.broadcast } }
    }.getOrDefault(emptyList())
}

/** Endereços IPv4 locais (para mostrar ao usuário e montar URLs do DLNA). */
object LocalAddresses {
    data class Entry(val interfaceName: String, val address: Inet4Address, val prefixLength: Int)

    fun ipv4(): List<Entry> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
            .flatMap { nif ->
                nif.interfaceAddresses.mapNotNull { ia ->
                    (ia.address as? Inet4Address)?.let { Entry(nif.displayName ?: nif.name, it, ia.networkPrefixLength.toInt()) }
                }
            }
            .sortedBy { if (it.address.isSiteLocalAddress) 0 else 1 }
    }.getOrDefault(emptyList())

    /** O endereço local que está na mesma sub-rede de [remote] (ou o primeiro, na falta). */
    fun bestFor(remote: InetAddress): Inet4Address? {
        val all = ipv4()
        val r = remote as? Inet4Address ?: return all.firstOrNull()?.address
        return all.firstOrNull { sameSubnet(it.address, r, it.prefixLength) }?.address ?: all.firstOrNull()?.address
    }

    fun sameSubnet(a: Inet4Address, b: Inet4Address, prefix: Int): Boolean {
        if (prefix !in 1..32) return false
        val mask = if (prefix == 32) -1 else ((-1L shl (32 - prefix)).toInt())
        return (toInt(a) and mask) == (toInt(b) and mask)
    }

    private fun toInt(a: Inet4Address): Int = a.address.fold(0) { acc, b -> (acc shl 8) or (b.toInt() and 0xFF) }
}
