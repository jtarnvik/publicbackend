package com.tarnvik.publicbackend.commuter.service.util;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteMessage;
import com.tarnvik.publicbackend.commuter.model.commute.OfficeWeek;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class OfficeWeekMessageUtilTest {
  private static final LocalDate MONDAY = LocalDate.parse("2027-01-11");

  @Test
  void theDaysAreInTheTitle() {
    OfficeWeek week = OfficeWeek.builder().monday(MONDAY)
      .officeDay(MONDAY).officeDay(MONDAY.plusDays(1)).officeDay(MONDAY.plusDays(2))
      .officeDay(MONDAY.plusDays(3)).officeDay(MONDAY.plusDays(4)).build();

    assertThat(OfficeWeekMessageUtil.toMessage(week)).isEqualTo(
      new CommuteMessage("🗓️ Kontorsdagar: mån, tis, ons, tors, fre", "Gäller vecka 2, 11-15 januari."));
  }

  @Test
  void aWeekWithoutDaysSaysThatNothingWillCome() {
    assertThat(OfficeWeekMessageUtil.toMessage(OfficeWeek.builder().monday(MONDAY).build())).isEqualTo(
      new CommuteMessage("🗓️ Inga kontorsdagar inlagda",
        "Gäller vecka 2, 11-15 januari.\nInga rapporter kommer den veckan om du inte lägger in dagar."));
  }

  @Test
  void otherTitlesAndRepeatingEventsAreWarnedAbout() {
    OfficeWeek week = OfficeWeek.builder().monday(MONDAY).officeDay(MONDAY)
      .unknownTitle("OFICE").unknownTitle("Lunch").repeating(true).build();

    assertThat(OfficeWeekMessageUtil.toMessage(week).text()).isEqualTo("""
      Gäller vecka 2, 11-15 januari.
      Räknas inte som kontorsdag: OFICE, Lunch.
      Kalendern har en upprepad händelse. Bara dess första tillfälle räknas.""");
  }

  @Test
  void aWeekAcrossNewYearNamesBothMonths() {
    assertThat(OfficeWeekMessageUtil.toMessage(OfficeWeek.builder().monday(LocalDate.parse("2026-12-28")).build()).text())
      .startsWith("Gäller vecka 53, 28 december - 1 januari.");
  }
}
