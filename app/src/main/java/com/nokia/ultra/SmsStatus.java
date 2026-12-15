package com.nokia.ultra;

/** Android SMS provider type labels, kept independent of Android for unit testing. */
final class SmsStatus {
  private SmsStatus() {}

  static String label(int type) {
    switch (type) {
      case 1:
        return "Recebido";
      case 2:
        return "Enviado";
      case 3:
        return "Rascunho";
      case 4:
        return "Pendente";
      case 5:
        return "Falha ao enviar";
      case 6:
        return "Na fila";
      default:
        return "Estado desconhecido";
    }
  }
}
