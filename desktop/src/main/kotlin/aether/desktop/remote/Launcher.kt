package aether.desktop.remote

import aether.core.StreamingService
import aether.desktop.openUrl
import java.io.File

/**
 * Modo TV: abre o site oficial do serviço numa janela de app do Chrome (sem abas nem barra de
 * endereço), em tela cheia. Usa o perfil normal do Chrome, então o login fica salvo como no
 * navegador. Sem o Chrome, tenta o Edge e, por último, o navegador padrão.
 */
object Launcher {
    fun open(service: StreamingService) {
        val browser = chromePath() ?: edgePath()
        if (browser != null) {
            runCatching {
                ProcessBuilder(browser, "--app=${service.url}", "--start-fullscreen").start()
                return
            }
        }
        openUrl(service.url)
    }

    fun chromePath(): String? = find("Google/Chrome/Application/chrome.exe")

    private fun edgePath(): String? = find("Microsoft/Edge/Application/msedge.exe")

    private fun find(relative: String): String? =
        listOfNotNull(System.getenv("ProgramFiles"), System.getenv("ProgramFiles(x86)"), System.getenv("LOCALAPPDATA"))
            .map { File(it, relative) }
            .firstOrNull { it.isFile }?.absolutePath
}
