package com.nokia.ultra;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** User-visible diagnostics for the exact imported package, independent of handset skin. */
final class KoreanRuntimeDiagnostics {
  private static final Pattern AID = Pattern.compile("(?:AID[: ]+|AID:)([0-9A-Fa-f]{8})");

  private KoreanRuntimeDiagnostics() {}

  static String failure(String nativeMessage, String title, String sha256) {
    String original = nativeMessage == null ? "" : nativeMessage.trim();
    String message = original;
    if (original.contains("OMA DRM") || original.contains("DRM 보호")) {
      Matcher id = AID.matcher(original);
      String aid = id.find() ? id.group(1).toUpperCase(java.util.Locale.ROOT) : "";
      message = "Este item de instalação contém conteúdo criptografado OMA DRM (DCF)"
          + (aid.isEmpty() ? "。" : ", AID do conteúdo " + aid + "。")
          + "O pacote atual não possui autorização de descriptografia disponível; o núcleo não pode ler o programa."
          + "Jogos com o mesmo nome podem ter versões diferentes; importe a versão descriptografada na biblioteca de jogos local e selecione o novo item importado."
          + "Você pode verificar o AID e a impressão digital do arquivo em \"Informações do pacote do jogo\" para evitar iniciar itens de instalação criptografados antigos.";
    } else if (original.isEmpty()) {
      message = "O núcleo parou de funcionar e não forneceu motivo de erro. Verifique os arquivos importados nas informações do pacote do jogo.";
    }
    return message + "\n\nJogos:" + title + "\nAssinatura do ZIP:" + fingerprint(sha256);
  }

  static String fingerprint(String sha256) {
    return sha256 != null && sha256.matches("[0-9a-fA-F]{64}") ? sha256 : "Desconhecido";
  }

  static String packageInfo(String title, String sha256, long bytes, String nativeReport) {
    return "Jogos:" + title + "\nTamanho do ZIP:" + bytes + " bytes\nSHA-256: " + fingerprint(sha256)
        + "\n\nIdentificação do núcleo:\n" + (nativeReport == null || nativeReport.trim().isEmpty() ? "Nenhuma informação de identificação retornada" : nativeReport)
        + "\nA marca de criptografia do mesmo arquivo é determinada pelo conteúdo do pacote; a aparência da carcaça não a altera.";
  }
}
