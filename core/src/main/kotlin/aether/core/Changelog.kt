package aether.core

/**
 * Histórico de versões exibido em "Sobre" (PC e Android). Ao lançar uma versão, adicione a
 * entrada aqui (mais nova primeiro) e atualize o CHANGELOG.md.
 */
data class ChangelogEntry(val version: String, val date: String, val notes: List<String>)

val CHANGELOG = listOf(
    ChangelogEntry(
        "0.2.0", "2026-12-17",
        listOf(
            "PC: Modo TV. Atalhos abrem Netflix, Prime Video, HBO Max, Crunchyroll e YouTube no Google Chrome, em tela cheia e com a sua conta.",
            "Android: nova aba Controle. O celular vira o controle remoto do PC: setas e OK, play/pausa, ±10 s, volume, voltar, tela cheia, touchpad e teclado.",
            "Pareamento por código de 4 dígitos mostrado no PC; a lista de celulares autorizados fica no app do PC, com o botão Remover.",
            "Android: \"Som só no PC\" no espelhamento. O som de mídia do celular é desligado e volta ao parar; notificações, ligações e alarmes continuam no celular.",
            "Android: botões Vol − e Vol + na notificação do espelhamento controlam o volume no PC.",
            "Android: \"Buscar um app para espelhar\". Uma lista com busca mostra os apps do celular; o escolhido abre sozinho quando o espelhamento começa.",
            "PC e Android: tela Sobre renovada, com foto, tecnologias, links (site, GitHub e LinkedIn) e licenças.",
        ),
    ),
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
