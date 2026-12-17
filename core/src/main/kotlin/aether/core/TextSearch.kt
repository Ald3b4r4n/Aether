package aether.core

import java.text.Normalizer

/** Busca por nome sem diferenciar maiúsculas nem acentos ("musica" acha "Música"). */
object TextSearch {
    private val marks = Regex("\\p{Mn}+")

    fun normalize(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD).replace(marks, "").lowercase().trim()

    /**
     * Itens em que todas as palavras da busca aparecem no nome. Nomes que começam com a busca vêm
     * primeiro; no resto, a ordem original é mantida. Busca vazia devolve tudo.
     */
    fun <T> filter(items: List<T>, query: String, name: (T) -> String): List<T> {
        val q = normalize(query)
        if (q.isEmpty()) return items
        val words = q.split(' ').filter { it.isNotEmpty() }
        return items.map { it to normalize(name(it)) }
            .filter { (_, n) -> words.all { it in n } }
            .sortedBy { (_, n) -> if (n.startsWith(q)) 0 else 1 }
            .map { it.first }
    }
}
