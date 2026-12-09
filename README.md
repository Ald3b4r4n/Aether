# Aether

<p align="center"><img src="art/aether.png" width="128" alt="Aether"></p>

<p align="center">
  <a href="https://github.com/Ald3b4r4n/Aether/releases/latest"><img alt="Release" src="https://img.shields.io/github/v/release/Ald3b4r4n/Aether?label=download&color=38bdf8"></a>
  <a href="LICENSE"><img alt="Licença GPL-3.0" src="https://img.shields.io/badge/licen%C3%A7a-GPL--3.0-8b5cf6"></a>
</p>

**Aether transforma o PC em uma central de mídia na rede local, como uma TV.** O PC aparece na lista
"Transmitir para" dos apps compatíveis com **DLNA/UPnP**, e o app Android **espelha a tela e o áudio**
do celular no PC e envia links de vídeo para o PC tocar.

Feito em Kotlin: um app de computador (Compose Desktop) e um app Android (Jetpack Compose), com um
núcleo compartilhado.

## O que funciona

| Recurso | Como usar |
|---|---|
| **Receptor DLNA (Digital Media Renderer)** | Apps como VLC, BubbleUPnP, Web Video Caster e Kodi encontram o PC pela rede e mandam o vídeo. Play, pausa, avançar, volume e barra de progresso funcionam pelo app de controle. |
| **Espelhamento do celular** | No app Android, escolha o PC e toque em **Espelhar agora**. Vai a tela em H.264 (até 1080p, 60 fps) e o áudio dos apps em AAC. Ao girar o celular, a imagem acompanha. |
| **Tocar link no PC** | Cole um link de vídeo/áudio no app ou use o **Compartilhar** de outro app → "Tocar no PC (Aether)". |
| **Tela de TV no PC** | Janela própria: **F11** ou duplo clique para tela cheia, espaço pausa, ← → pulam 10 s, ↑ ↓ volume, M silencia. |
| **Atualização automática** | PC e celular verificam o GitHub ao abrir (e o PC a cada 6 h), avisam da versão nova e baixam, conferem o SHA-256 e instalam pelo próprio app. |

## Limites (importante)

- **Netflix, Prime Video, Disney+, Max e afins não funcionam**, nem como "Transmitir" nem pelo espelhamento.
  - O botão de transmitir desses apps só aceita aparelhos certificados (Chromecast com certificado do Google,
    TVs homologadas pela Netflix etc.). Um receptor aberto não tem como se passar por um deles.
  - Esses apps bloqueiam a captura de tela e de áudio (DRM). No espelhamento eles aparecem **pretos e sem som**.
    É uma proteção dos próprios apps e do Android, e o Aether a respeita: não há nem haverá contorno de DRM neste projeto.
- O PC precisa do **VLC 64 bits** instalado (o Aether usa a libVLC para tocar). Sem ele, o app avisa e oferece o download.
- O áudio no espelhamento exige Android 10+ e a permissão de microfone, que é como o Android chama a permissão de
  capturar o som dos apps. O microfone em si não é gravado. Apps podem proibir a captura do áudio deles.

## Instalação

Baixe em **[Releases](https://github.com/Ald3b4r4n/Aether/releases/latest)**:

- **Windows**: `Aether-X.Y.Z-windows-x64.msi`. Na primeira vez, clique em **Permitir no Firewall** dentro do app.
- **Android**: `Aether-X.Y.Z-android.apk` (Android 10 ou mais novo).

O celular e o PC precisam estar na mesma rede. Se a descoberta automática não achar o PC, use o **+** no app
Android e digite o IP mostrado no PC em **Rede**.

## Como funciona

```
 celular (Android)                                    PC (Windows)
 ┌───────────────────────┐   UDP 47801  descoberta   ┌──────────────────────────┐
 │ MediaProjection       │ ────────────────────────▶ │ DiscoveryResponder       │
 │  └ H.264 (MediaCodec) │   TCP 47800  quadros      │ MirrorServer             │
 │ AudioPlaybackCapture  │ ────────────────────────▶ │  └ TsMuxer → MPEG-TS     │
 │  └ AAC (MediaCodec)   │   (Aether, ver core/)     │     └ HTTP 127.0.0.1 ──┐ │
 └───────────────────────┘                           │                        ▼ │
 apps com DLNA ──── SSDP UDP 1900 / HTTP 47802 ────▶ │ DlnaRenderer ──▶ Player (libVLC) │
                                                     └──────────────────────────┘
```

| Módulo | Conteúdo |
|---|---|
| `core/` | Protocolo do Aether (quadros sobre TCP), descoberta UDP, histórico de versões. Kotlin/JVM puro, usado pelos dois apps. |
| `desktop/` | Receptor: SSDP + UPnP AV (AVTransport, RenderingControl, ConnectionManager, eventos GENA), servidor de espelhamento, muxer MPEG-TS, player VLC, atualizador, telas. |
| `android/` | Descoberta, espelhamento (serviço em primeiro plano), envio de links, atualizador, telas. |

Portas: TCP 47800 (espelhamento), UDP 47801 (descoberta), TCP 47802 (DLNA), UDP 1900 (SSDP).

## Compilar

Requisitos: JDK 17+ (testado com 21) e Android SDK (API 37). Crie `local.properties` com `sdk.dir=...`.

```powershell
.\gradlew.bat :core:test :desktop:test      # testes
.\gradlew.bat :desktop:run                  # abre o receptor no PC
.\gradlew.bat :desktop:packageMsi           # instalador do Windows
.\gradlew.bat :android:assembleDebug        # APK de teste
```

## Publicar uma versão (e alimentar o auto-update)

1. Atualize `aether.version` em `gradle.properties`, `core/src/main/kotlin/aether/core/Changelog.kt` e `CHANGELOG.md`.
2. Crie e envie a tag: `git tag v0.2.0` e `git push origin v0.2.0`.
3. O workflow **Release** gera `Aether-X.Y.Z-windows-x64.msi`, `Aether-X.Y.Z-android.apk` e `SHA256SUMS.txt` e cria a release.
   Os apps instalados passam a oferecer a atualização.

Segredos necessários no repositório (Settings → Secrets → Actions), para o APK sair sempre com a mesma assinatura:
`AETHER_KEYSTORE_BASE64` (o `.jks` em base64), `AETHER_KEYSTORE_PASSWORD`, `AETHER_KEY_ALIAS`, `AETHER_KEY_PASSWORD`.
Para assinar localmente, use `keystore.properties` na raiz (fora do Git), com `storeFile`, `storePassword`, `keyAlias` e `keyPassword`.

## Desenvolvedor

**Antônio Rafael**, Engenheiro de Software
🌐 [antoniorafael.com.br](https://www.antoniorafael.com.br/)

Engenheiro de software. Desenvolvo aplicativos e programas: aplicativos de celular em Kotlin e Flutter e
programas de computador em C, C#, C++, Kotlin, entre outras linguagens.

## Licença

[GPL-3.0](LICENSE). O Aether usa a [vlcj](https://github.com/caprica/vlcj) (GPL-3.0) para controlar o VLC.
