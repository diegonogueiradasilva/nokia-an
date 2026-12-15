package com.nokia.ultra;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.Test;

public final class SmsStatusTest {
  @Test
  public void providerTypesHaveDistinctAccurateLabels() {
    assertEquals("Recebido", SmsStatus.label(1));
    assertEquals("Enviado", SmsStatus.label(2));
    assertEquals("Rascunho", SmsStatus.label(3));
    assertEquals("Pendente", SmsStatus.label(4));
    assertEquals("Falha ao enviar", SmsStatus.label(5));
    assertEquals("Na fila", SmsStatus.label(6));
  }

  @Test
  public void unsentAndUnknownTypesNeverClaimSent() {
    for (int type : new int[] {-1, 0, 1, 3, 4, 5, 6, 7, Integer.MAX_VALUE}) {
      assertNotEquals("Enviado", SmsStatus.label(type));
    }
    assertEquals("Estado desconhecido", SmsStatus.label(0));
    assertEquals("Estado desconhecido", SmsStatus.label(7));
  }
}
