package aether.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RemoteTest {
    private fun roundTrip(f: Frame): Frame {
        val out = ByteArrayOutputStream()
        FrameWriter(out).apply { writeHeader(); write(f) }
        val r = FrameReader(ByteArrayInputStream(out.toByteArray()))
        r.readHeader()
        return r.read()!!
    }

    @Test
    fun comandosIdaEVolta() {
        val cmds = listOf(
            RemoteCommand.Key(RemoteKey.PLAY_PAUSE),
            RemoteCommand.Move(-12, 30),
            RemoteCommand.Click(MouseButton.RIGHT, double = true),
            RemoteCommand.Scroll(-3),
            RemoteCommand.Text("Ação = 1\nlinha 2"),
            RemoteCommand.Launch("netflix"),
        )
        cmds.forEach { assertEquals(it, RemoteCommand.from(roundTrip(it.toFrame()))) }
    }

    @Test
    fun comandosInvalidosSaoIgnoradosOuLimitados() {
        fun frame(vararg kv: Pair<String, String>) = Frame(FrameType.REMOTE, payload = KeyValues.encode(mapOf(*kv)))
        assertNull(RemoteCommand.from(frame("t" to "launch", "s" to "site-qualquer")))
        assertNull(RemoteCommand.from(frame("t" to "key", "k" to "nada")))
        assertNull(RemoteCommand.from(frame("t" to "futuro")))
        assertEquals(RemoteCommand.Move(RemoteCommand.MAX_MOVE, -RemoteCommand.MAX_MOVE), RemoteCommand.from(frame("t" to "move", "x" to "99999", "y" to "-99999")))
        assertEquals(RemoteCommand.MAX_TEXT, (RemoteCommand.from(frame("t" to "text", "v" to "a".repeat(5000))) as RemoteCommand.Text).text.length)
    }

    @Test
    fun statusEPareamento() {
        val st = RemoteStatus(RemoteStatus.State.PAIRING, "Aether (PC)", "Código errado")
        assertEquals(st, RemoteStatus.from(roundTrip(st.toFrame())))
        assertEquals("0427", PairCode.from(roundTrip(PairCode.frame("0427"))))
        val h = Hello(SessionMode.REMOTE, "Pixel", "0.2.0", deviceId = "abc-123")
        val back = Hello.from(roundTrip(h.toFrame()))
        assertEquals(SessionMode.REMOTE, back.mode)
        assertEquals("abc-123", back.deviceId)
    }

    @Test
    fun servicosDoModoTv() {
        assertEquals(listOf("netflix", "prime", "hbomax", "crunchyroll", "youtube"), StreamingServices.ALL.map { it.id })
        StreamingServices.ALL.forEach { assert(it.url.startsWith("https://")) }
    }
}
