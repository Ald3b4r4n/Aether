package aether.core

import kotlin.test.Test
import kotlin.test.assertEquals

class TextSearchTest {
    private val apps = listOf("Câmera", "Google Play Música", "Música", "Play Store", "YouTube", "YouTube Music")
    private fun find(q: String) = TextSearch.filter(apps, q) { it }

    @Test
    fun ignoraAcentosEMaiusculas() {
        assertEquals(listOf("Câmera"), find("CAMERA"))
        assertEquals(listOf("Câmera"), find("câm"))
    }

    @Test
    fun quemComecaComABuscaVemPrimeiro() {
        assertEquals(listOf("Música", "Google Play Música"), find("musica"))
        assertEquals(listOf("Play Store", "Google Play Música"), find("play"))
    }

    @Test
    fun variasPalavrasBuscaVaziaESemResultado() {
        assertEquals(listOf("YouTube Music"), find("music  you"))
        assertEquals(apps, find("   "))
        assertEquals(emptyList(), find("xyz"))
    }
}
