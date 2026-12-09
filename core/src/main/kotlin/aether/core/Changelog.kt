package aether.core

/**
 * Histórico de versões exibido em "Sobre" (PC e Android). Ao lançar uma versão, adicione a
 * entrada aqui (mais nova primeiro) e atualize o CHANGELOG.md.
 */
data class ChangelogEntry(val version: String, val date: String, val notes: List<String>)

val CHANGELOG = listOf(
    ChangelogEntry(
        "0.1.0", "2026-12-09",
        listOf(
            "Primeira versão do Aether.",
            "PC: receptor DLNA/UPnP. Apps com \"Transmitir\" por DLNA (VLC, BubbleUPnP, Web Video Caster e outros) enxergam o PC como uma TV.",
            "PC: tela própria com tela cheia (F11 ou duplo clique) para os vídeos recebidos.",
            "Android: espelhamento da tela e do áudio do celular para o PC pela rede local.",
            "Android: envio de links de vídeo para o PC tocar, também pelo menu Compartilhar de outros apps.",
            "PC e Android: aviso de versão nova com download e atualização pelo próprio app.",
            "Nova tela Sobre, com versão, novidades e contato do desenvolvedor.",
        ),
    ),
)
