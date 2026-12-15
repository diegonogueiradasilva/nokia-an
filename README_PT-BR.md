# nokia ultra — versão em português brasileiro

Fork do [afeimod/nokia-an](https://github.com/afeimod/nokia-an) (GPL-3.0), emulador S60 que junta EKA2L1 (Symbian) e JL-Mod (Java) com seis carcaças Nokia: Ultra, N79, 5730, 5320, N82 e N-Gage QD, além do modo sem carcaça.

## O que mudou neste fork

- **Interface traduzida para português brasileiro**: menus, configurações, páginas internas, mensagens e descrições (a interface original é chinês direto no código, sem arquivo de idiomas). Mantidos em chinês apenas o nome do modo de entrada chinês (中文, com teclado pinyin) e os nomes das operadoras chinesas, que são comparados com os dados reais do chip.
- **Filtros novos no filtro global do LCD** (Configurações → Filtro global do LCD):
  - Presets **CRT (TV de tubo)**, **NTSC (TV antiga)** e **Cores vivas**;
  - Controles de **Saturação, Contraste, Brilho, Gama** e **NTSC**, com ajuste por controle deslizante e salvamento automático.
- Já existiam no original: presets TFT/IPS/STN/vidro/LCD verde/âmbar/Nokia antigo, grade de pixels RGB, linhas de varredura, vinheta, reflexo, ruído, textura fosca e, nos jogos, filtros nearest (pixel perfect), linear (bilinear), nitidez, HQX, xBR, scanlines, grade de pontos e CRT, com upscale de 1× a 4× e proporção original/esticar.

## Baixar

APK pronto na página de Releases deste repositório. Instala por cima do original (mesmo pacote `com.nokia.ultra`), mantendo jogos e saves; para voltar ao original, instale o APK dele por cima.

## Como usar (resumo)

- Ligar: segure por ~1 segundo a tecla quadrada grande (Ultra) ou a tecla vermelha de desligar (outras carcaças).
- Trocar a carcaça: Menu principal → Ferramentas → Configurações → Aparência do aparelho.
- Jogos Symbian (SIS/SISX) e Java (JAR/JAD) ficam na pasta Jogos.

## Compilar

GitHub Actions: workflow "Build APK pt-BR" (manual) gera o APK debug e publica na release. Local: JDK 17 + Android SDK 35, `./gradlew :app:assembleDebug`.

Licença GPL-3.0, como o original. Firmware, ROMs e áudios Nokia incluídos pelo projeto original seguem os direitos dos respectivos donos.
