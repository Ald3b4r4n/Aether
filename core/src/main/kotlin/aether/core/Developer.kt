package aether.core

/**
 * Dados da tela "Sobre", iguais no PC e no Android (mesmo conteúdo do Vortex e do Nephalem).
 */
object Developer {
    const val NAME = "Antônio Rafael"
    const val ROLE = "Desenvolvedor Android e Desktop"
    const val COMPANY = "CEO — A&R Software Development"

    const val WORK =
        "Projeto e desenvolvo aplicativos Android, nativos em Kotlin e multiplataforma em Flutter, " +
            "e softwares para desktop em C, C++, C#, Kotlin e Python. Arquitetura sólida, desempenho e qualidade, " +
            "do protótipo à entrega."
    const val BIO =
        "Engenheiro de Software, policial militar, casado e pai. Fundei a A&R Software Development " +
            "para construir produtos digitais que resolvem problemas reais do dia a dia."

    const val ANDROID_LEAD = "Apps nativos e multiplataforma, offline-first."
    val ANDROID_STACK = listOf("Kotlin", "Jetpack Compose", "Flutter", "Dart", "Room")

    const val DESKTOP_LEAD = "Software para Windows, do utilitário ao runtime nativo."
    val DESKTOP_STACK = listOf("C", "C++", "C#", "Python", "Kotlin", "Compose Multiplatform", "CMake")

    const val SITE_URL = "https://www.antoniorafael.com.br/"
    const val COMPANY_URL = "https://www.arsoftwaredevelopment.com.br/"
    const val GITHUB_URL = "https://github.com/Ald3b4r4n"
    const val LINKEDIN_URL = "https://www.linkedin.com/in/antonio-rafael-souza-cruz-de-noronha-249539111/"
    const val LINKEDIN_NAME = "Antônio Rafael Souza Cruz de Noronha"
}

/** Componente de terceiros ou aviso mostrado em "Licenças". */
data class LicenseEntry(val title: String, val detail: String)

private val TRADEMARKS = LicenseEntry(
    "Netflix, Prime Video, HBO Max, Crunchyroll e YouTube",
    "Marcas dos respectivos donos. O Aether não tem vínculo com esses serviços: só abre o site oficial, com a sua conta.",
)

val DESKTOP_LICENSES = listOf(
    LicenseEntry("Aether", "GPL-3.0 · © 2026 ${Developer.NAME}"),
    LicenseEntry("vlcj", "GPL-3.0 · © Caprica Software. Controla o VLC instalado no PC."),
    LicenseEntry("VLC media player", "Projeto VideoLAN, GPL-2.0 ou posterior. Não acompanha o Aether: é instalado à parte."),
    LicenseEntry("Kotlin, Compose Multiplatform, JNA", "Apache License 2.0"),
    TRADEMARKS,
)

val ANDROID_LICENSES = listOf(
    LicenseEntry("Aether", "GPL-3.0 · © 2026 ${Developer.NAME}"),
    LicenseEntry("Kotlin, Jetpack Compose, AndroidX", "Apache License 2.0"),
    TRADEMARKS,
)
