package com.chipin.chipin.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;

// One place that says what "this week" means for tree planting: Monday to Sunday, Asia/Dhaka time.
public final class TreeWeek {

    public static final ZoneId ZONE = ZoneId.of("Asia/Dhaka");

    private TreeWeek() {}

    // The Monday that starts the week containing the given moment (Dhaka time).
    public static LocalDate weekStartFor(ZonedDateTime moment) {
        return moment.withZoneSameInstant(ZONE).toLocalDate()
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    public static LocalDate currentWeekStart() {
        return weekStartFor(ZonedDateTime.now(ZONE));
    }

    public static LocalDate previousWeekStart(LocalDate weekStart) {
        return weekStart.minusWeeks(1);
    }
}