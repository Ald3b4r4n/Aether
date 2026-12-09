package aether.core

/** Constantes compartilhadas entre o receptor (PC) e o app do celular. */
object Aether {
    const val NAME = "Aether"

    /** TCP: espelhamento de tela e comandos (enviar link) do celular para o PC. */
    const val TCP_PORT = 47800

    /** UDP: descoberta do PC na rede local. */
    const val DISCOVERY_PORT = 47801

    /** TCP: servidor HTTP do receptor DLNA/UPnP (descrição, controle e eventos). */
    const val DLNA_HTTP_PORT = 47802

    /** UDP multicast do SSDP (descoberta UPnP/DLNA). */
    const val SSDP_PORT = 1900

    const val PROTOCOL_VERSION = 1

    /** Repositório no GitHub (código-fonte e atualizações). */
    const val REPO = "Ald3b4r4n/Aether"
    const val REPO_URL = "https://github.com/$REPO"
}
