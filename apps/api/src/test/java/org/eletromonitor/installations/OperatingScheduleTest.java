package org.eletromonitor.installations;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OperatingScheduleTest {
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 30);
    private static final LocalDate TUESDAY = MONDAY.plusDays(1);

    @Test
    void overnightWindowUsesInclusiveOpeningAndExclusiveClosing() {
        var schedule = new OperatingSchedule(List.of(window("MONDAY", "22:00", "02:00")), List.of());

        assertFalse(schedule.isOpen(MONDAY, time("21:59")));
        assertTrue(schedule.isOpen(MONDAY, time("22:00")));
        assertTrue(schedule.isOpen(TUESDAY, time("01:59")));
        assertFalse(schedule.isOpen(TUESDAY, time("02:00")));
    }

    @Test
    void closureOverridesCarryAndExceptionCanReplaceTheWeeklyWindow() {
        var closed = new OperatingSchedule(List.of(window("MONDAY", "22:00", "02:00")),
            List.of(new OperatingSchedule.ExceptionDay(TUESDAY, true, null, null)));
        var replacement = new OperatingSchedule(List.of(window("MONDAY", "09:00", "16:00")),
            List.of(new OperatingSchedule.ExceptionDay(MONDAY, false, time("23:00"), time("03:00"))));

        assertFalse(closed.isOpen(TUESDAY, time("01:00")));
        assertFalse(replacement.isOpen(MONDAY, time("10:00")));
        assertTrue(replacement.isOpen(TUESDAY, time("02:30")));
    }

    @Test
    void validityRequiresDistinctExceptionDatesAndMinuteResolution() {
        var exception = new OperatingSchedule.ExceptionDay(MONDAY, true, null, null);
        assertThrows(IllegalArgumentException.class, () -> new OperatingSchedule(List.of(), List.of(exception, exception)).validate());
        assertThrows(IllegalArgumentException.class, () -> new OperatingSchedule(List.of(window("MONDAY", "10:00:01", "12:00")), List.of()).validate());
        assertThrows(IllegalArgumentException.class, () -> new OperatingSchedule(List.of(window("MONDAY", "10:00", "10:00")), List.of()).validate());

        var allDay = new OperatingSchedule(List.of(window("MONDAY", "00:00", "00:00")), List.of());
        assertDoesNotThrow(allDay::validate);
        assertTrue(allDay.isOpen(MONDAY, time("23:59")));
        assertFalse(allDay.isOpen(TUESDAY, time("00:00")));
    }

    private static OperatingSchedule.Window window(String day, String starts, String ends) {
        return new OperatingSchedule.Window(day, time(starts), time(ends));
    }

    private static LocalTime time(String value) {
        return LocalTime.parse(value);
    }
}
