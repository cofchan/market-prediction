package com.stockpredictor.market;

import static java.time.DayOfWeek.*;
import static java.time.temporal.TemporalAdjusters.*;

import java.time.*;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Shared US equity session calendar for the supported index series, from 2000 onward. */
public final class ExchangeSessions {
  public static final ZoneId ZONE = ZoneId.of("America/New_York");
  private static final Set<LocalDate> SPECIAL_CLOSURES =
      Set.of(
          LocalDate.parse("2001-09-11"), LocalDate.parse("2001-09-12"),
          LocalDate.parse("2001-09-13"), LocalDate.parse("2001-09-14"),
          LocalDate.parse("2004-06-11"), LocalDate.parse("2007-01-02"),
          LocalDate.parse("2012-10-29"), LocalDate.parse("2012-10-30"),
          LocalDate.parse("2018-12-05"), LocalDate.parse("2025-01-09"));
  private static final ConcurrentHashMap<Integer, Set<LocalDate>> HOLIDAYS =
      new ConcurrentHashMap<>();

  private ExchangeSessions() {}

  public static boolean isSession(LocalDate date) {
    return date.getYear() >= 2000
        && date.getYear() <= 2099
        && date.getDayOfWeek() != SATURDAY
        && date.getDayOfWeek() != SUNDAY
        && !SPECIAL_CLOSURES.contains(date)
        && !HOLIDAYS.computeIfAbsent(date.getYear(), ExchangeSessions::holidays).contains(date);
  }

  public static Instant close(LocalDate date) {
    if (!isSession(date)) {
      throw new IllegalArgumentException("No supported exchange session on " + date);
    }
    LocalDate thanksgiving =
        LocalDate.of(date.getYear(), 11, 1).with(dayOfWeekInMonth(4, THURSDAY));
    boolean early =
        date.equals(thanksgiving.plusDays(1))
            || (date.getMonthValue() == 12 && date.getDayOfMonth() == 24)
            || (date.getMonthValue() == 7
                && (date.getDayOfMonth() == 3
                    || (date.getYear() <= 2012
                        && date.getDayOfMonth() == 5
                        && date.getDayOfWeek() == FRIDAY)));
    return date.atTime(early ? 13 : 16, 0).atZone(ZONE).toInstant();
  }

  public static LocalDate latestClosed(Instant instant) {
    LocalDate date = instant.atZone(ZONE).toLocalDate();
    if (date.getYear() < 2000 || date.getYear() > 2099) {
      throw new IllegalArgumentException("Date outside the exchange calendar");
    }
    if (isSession(date) && !close(date).isAfter(instant)) {
      return date;
    }
    return previous(date);
  }

  public static LocalDate previous(LocalDate date) {
    do {
      date = date.minusDays(1);
      if (date.getYear() < 2000) {
        throw new IllegalArgumentException("Date outside the exchange calendar");
      }
    } while (!isSession(date));
    return date;
  }

  private static Set<LocalDate> holidays(int year) {
    LocalDate newYear = LocalDate.of(year, 1, 1);
    Set<LocalDate> holidays =
        new HashSet<>(
            Set.of(
                newYear.getDayOfWeek() == SUNDAY ? newYear.plusDays(1) : newYear,
                newYear.with(dayOfWeekInMonth(3, MONDAY)),
                LocalDate.of(year, 2, 1).with(dayOfWeekInMonth(3, MONDAY)),
                easter(year).minusDays(2),
                LocalDate.of(year, 5, 31).with(previousOrSame(MONDAY)),
                observed(LocalDate.of(year, 7, 4)),
                LocalDate.of(year, 9, 1).with(firstInMonth(MONDAY)),
                LocalDate.of(year, 11, 1).with(dayOfWeekInMonth(4, THURSDAY)),
                observed(LocalDate.of(year, 12, 25))));
    if (year >= 2022) {
      holidays.add(observed(LocalDate.of(year, 6, 19)));
    }
    return Set.copyOf(holidays);
  }

  private static LocalDate observed(LocalDate date) {
    return switch (date.getDayOfWeek()) {
      case SATURDAY -> date.minusDays(1);
      case SUNDAY -> date.plusDays(1);
      default -> date;
    };
  }

  // Gregorian computus, used to locate Good Friday.
  private static LocalDate easter(int year) {
    int golden = year % 19;
    int century = year / 100;
    int remainder = year % 100;
    int correction =
        (19 * golden + century - century / 4 - (century - (century + 8) / 25 + 1) / 3 + 15) % 30;
    int weekday = (32 + 2 * (century % 4) + 2 * (remainder / 4) - correction - remainder % 4) % 7;
    int monthDay =
        correction + weekday - 7 * ((golden + 11 * correction + 22 * weekday) / 451) + 114;
    return LocalDate.of(year, monthDay / 31, monthDay % 31 + 1);
  }
}
