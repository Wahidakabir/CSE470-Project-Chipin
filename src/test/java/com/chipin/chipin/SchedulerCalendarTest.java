package com.chipin.chipin;

import com.chipin.chipin.dto.ScheduleView;
import com.chipin.chipin.model.SettlementSchedule;
import com.chipin.chipin.service.SchedulerCalendar;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

// Feature 4: the settlement calendar marks the right days.
class SchedulerCalendarTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);

    private ScheduleView schedule(String frequency, int day, boolean active, LocalDate next) {
        SettlementSchedule s = new SettlementSchedule();
        s.setFrequency(frequency);
        s.setDayValue(day);
        s.setActive(active);
        s.setNextRunDate(next);
        s.setMembersCsv("Afifa,Mufliha");
        s.setRunMode(SettlementSchedule.MODE_REMINDER);
        return new ScheduleView(s, TODAY);
    }

    private SchedulerCalendar.Day dayOf(SchedulerCalendar.Month month, LocalDate date) {
        return month.getWeeks().stream().flatMap(List::stream)
                .filter(d -> d.getDate().equals(date)).findFirst().orElseThrow();
    }

    @Test
    void laysOutWholeWeeksStartingOnMonday() {
        SchedulerCalendar.Month m = SchedulerCalendar.build(YearMonth.of(2026, 12), List.of(), TODAY);
        assertEquals("December 2026", m.getTitle());
        assertEquals("2026-11", m.getPrevious());
        assertEquals("2027-01", m.getNext());
        assertTrue(m.getWeeks().stream().allMatch(w -> w.size() == 7));
        assertEquals(LocalDate.of(2026, 11, 30), m.getWeeks().get(0).get(0).getDate());
        assertFalse(dayOf(m, LocalDate.of(2026, 11, 30)).isInMonth());
        assertTrue(dayOf(m, TODAY).isToday());
    }

    @Test
    void marksTheLastDayOfTheMonthForAMonthlySchedule() {
        ScheduleView s = schedule("MONTHLY", 0, true, LocalDate.of(2026, 12, 31));
        SchedulerCalendar.Month m = SchedulerCalendar.build(YearMonth.of(2026, 12), List.of(s), TODAY);
        assertEquals(1, dayOf(m, LocalDate.of(2026, 12, 31)).getSchedules());
        assertEquals(0, dayOf(m, LocalDate.of(2026, 12, 30)).getSchedules());
    }

    @Test
    void marksEveryMatchingWeekdayFromTheNextRunDateOn() {
        ScheduleView s = schedule("WEEKLY", 5, true, LocalDate.of(2026, 12, 25)); // Fridays
        SchedulerCalendar.Month m = SchedulerCalendar.build(YearMonth.of(2026, 12), List.of(s), TODAY);
        assertEquals(0, dayOf(m, LocalDate.of(2026, 12, 18)).getSchedules()); // before the next run
        assertEquals(1, dayOf(m, LocalDate.of(2026, 12, 25)).getSchedules());
        assertEquals(1, dayOf(m, LocalDate.of(2027, 1, 1)).getSchedules());
    }

    @Test
    void ignoresPausedSchedulesAndCountsOverlaps() {
        ScheduleView paused = schedule("MONTHLY", 0, false, LocalDate.of(2026, 12, 31));
        ScheduleView a = schedule("MONTHLY", 0, true, LocalDate.of(2026, 12, 31));
        ScheduleView b = schedule("MONTHLY", 31, true, LocalDate.of(2026, 12, 31));
        SchedulerCalendar.Month m = SchedulerCalendar.build(YearMonth.of(2026, 12), List.of(paused, a, b), TODAY);
        assertEquals(2, dayOf(m, LocalDate.of(2026, 12, 31)).getSchedules());
    }
}
