package com.chipin.chipin.service;

import com.chipin.chipin.dto.ScheduleView;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// Feature 4: lays out one month of the settlement calendar (Monday first) and marks the days
// when an active schedule will run. No database, so it is easy to test.
public final class SchedulerCalendar {

    private SchedulerCalendar() {}

    public static Month build(YearMonth month, List<ScheduleView> schedules, LocalDate today) {
        LocalDate gridStart = month.atDay(1).with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate gridEnd = month.atEndOfMonth().with(java.time.temporal.TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));

        // How many schedules run on each date of the grid.
        Map<LocalDate, Integer> runs = new HashMap<>();
        for (ScheduleView s : schedules) {
            if (!s.isActive() || s.getNextRunDate() == null) {
                continue;
            }
            LocalDate from = s.getNextRunDate().isAfter(gridStart) ? s.getNextRunDate() : gridStart;
            LocalDate date = SettlementDateCalculator.nextOnOrAfter(s.getFrequency(), s.getDayValue(), from);
            while (!date.isAfter(gridEnd)) {
                runs.merge(date, 1, Integer::sum);
                date = SettlementDateCalculator.nextAfter(s.getFrequency(), s.getDayValue(), date);
            }
        }

        List<List<Day>> weeks = new ArrayList<>();
        List<Day> week = new ArrayList<>();
        for (LocalDate d = gridStart; !d.isAfter(gridEnd); d = d.plusDays(1)) {
            week.add(new Day(d, YearMonth.from(d).equals(month), d.equals(today), runs.getOrDefault(d, 0)));
            if (week.size() == 7) {
                weeks.add(week);
                week = new ArrayList<>();
            }
        }
        return new Month(month, weeks);
    }

    // One square of the calendar.
    public static final class Day {
        private final LocalDate date;
        private final boolean inMonth;
        private final boolean today;
        private final int schedules;

        Day(LocalDate date, boolean inMonth, boolean today, int schedules) {
            this.date = date;
            this.inMonth = inMonth;
            this.today = today;
            this.schedules = schedules;
        }

        public LocalDate getDate() { return date; }
        public int getDayOfMonth() { return date.getDayOfMonth(); }
        public boolean isInMonth() { return inMonth; }
        public boolean isToday() { return today; }
        public int getSchedules() { return schedules; }
    }

    // A month of weeks, with the neighbouring months for the Previous and Next links.
    public static final class Month {
        private final YearMonth month;
        private final List<List<Day>> weeks;

        Month(YearMonth month, List<List<Day>> weeks) {
            this.month = month;
            this.weeks = weeks;
        }

        public String getTitle() {
            return month.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + month.getYear();
        }
        public List<List<Day>> getWeeks() { return weeks; }
        public String getPrevious() { return month.minusMonths(1).toString(); }
        public String getNext() { return month.plusMonths(1).toString(); }
    }
}
