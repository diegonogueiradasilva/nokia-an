package com.nokia.ultra;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.TimeZone;
import org.junit.Test;

public class ChineseLunarCalendarTest {
  private static ChineseLunarCalendar.LunarDate lunar(int year, int month, int day) {
    return ChineseLunarCalendar.fromGregorian(year, month, day);
  }

  @Test
  public void newYearAndEveCrossGregorianYearCorrectly() {
    ChineseLunarCalendar.LunarDate eve = lunar(2024, 2, 9);
    assertEquals(2023, eve.year);
    assertEquals(12, eve.month);
    assertEquals(30, eve.day);
    assertEquals("Véspera de Ano Novo Chinês", eve.festival);

    ChineseLunarCalendar.LunarDate newYear = lunar(2024, 2, 10);
    assertEquals(2024, newYear.year);
    assertEquals(1, newYear.month);
    assertEquals(1, newYear.day);
    assertFalse(newYear.leap);
    assertEquals("Ano Novo Chinês", newYear.festival);
    assertEquals("1º Lunar", newYear.dayLabel);
    assertEquals("Calendário lunar 2024 Primeiro mês lunar 1º Lunar", newYear.fullText);
  }

  @Test
  public void festivalsUseLunarDatesAndExcludeLeapMonthDuplicates() {
    assertEquals("Festival das Lanternas", lunar(2024, 2, 24).festival);
    assertEquals("Festival do Barco do Dragão", lunar(2024, 6, 10).festival);
    ChineseLunarCalendar.LunarDate midAutumn = lunar(2024, 9, 17);
    assertEquals(8, midAutumn.month);
    assertEquals(15, midAutumn.day);
    assertEquals("Festival do Meio do Outono", midAutumn.festival);
    assertEquals("Festival Chongyang", lunar(2024, 10, 11).festival);

    ChineseLunarCalendar.LunarDate leapMidMonth = lunar(2023, 4, 5);
    assertEquals(2, leapMidMonth.month);
    assertTrue(leapMidMonth.leap);
    assertEquals("", leapMidMonth.festival);
  }

  @Test
  public void leapMonthKeepsItsNumberAndHasLeapPrefix() {
    assertEquals(2, ChineseLunarCalendar.leapMonthForYear(2023));
    ChineseLunarCalendar.LunarDate leapStart = lunar(2023, 3, 22);
    assertEquals(2023, leapStart.year);
    assertEquals(2, leapStart.month);
    assertEquals(1, leapStart.day);
    assertTrue(leapStart.leap);
    assertEquals("Calendário lunar 2023 (mês bissexto) Fevereiro 1º Lunar", leapStart.fullText);

    ChineseLunarCalendar.LunarDate regularStart = lunar(2023, 2, 20);
    assertEquals(2, regularStart.month);
    assertFalse(regularStart.leap);
  }

  @Test
  public void supportedBoundaryIncludesFirstAndLastSolarDatesOnly() {
    ChineseLunarCalendar.LunarDate first = lunar(1900, 1, 31);
    assertEquals(1900, first.year);
    assertEquals(1, first.month);
    assertEquals(1, first.day);

    ChineseLunarCalendar.LunarDate last = lunar(2100, 2, 8);
    assertEquals(2099, last.year);
    assertEquals(12, last.month);
    assertEquals(30, last.day);
    assertThrows(IllegalArgumentException.class, () -> lunar(1900, 1, 30));
    assertThrows(IllegalArgumentException.class, () -> lunar(2100, 2, 9));
  }

  @Test
  public void conversionIsIndependentOfDefaultTimezoneAndDaylightSaving() {
    TimeZone original = TimeZone.getDefault();
    try {
      TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"));
      ChineseLunarCalendar.LunarDate pacific = lunar(2024, 3, 10);
      TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Apia"));
      ChineseLunarCalendar.LunarDate apia = lunar(2024, 3, 10);
      TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"));
      ChineseLunarCalendar.LunarDate shanghai = lunar(2024, 3, 10);

      assertEquals(pacific.year, apia.year);
      assertEquals(pacific.month, apia.month);
      assertEquals(pacific.day, apia.day);
      assertEquals(pacific.fullText, apia.fullText);
      assertEquals(pacific.fullText, shanghai.fullText);
    } finally {
      TimeZone.setDefault(original);
    }
  }

  @Test
  public void validatesGregorianDatesAndLunarYearQueryRange() {
    assertThrows(IllegalArgumentException.class, () -> lunar(2023, 2, 29));
    assertThrows(IllegalArgumentException.class, () -> lunar(2024, 13, 1));
    assertThrows(IllegalArgumentException.class,
        () -> ChineseLunarCalendar.leapMonthForYear(1899));
    assertThrows(IllegalArgumentException.class,
        () -> ChineseLunarCalendar.leapMonthForYear(2100));
    assertEquals(0, ChineseLunarCalendar.leapMonthForYear(2024));
  }
}
