package org.eletromonitor.installations;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

record OperatingSchedule(
    @NotNull @Size(max = 64) List<@NotNull @Valid Window> weekly,
    @NotNull @Size(max = 128) List<@NotNull @Valid ExceptionDay> exceptions
) {
    record Window(@NotNull @Pattern(regexp = "MONDAY|TUESDAY|WEDNESDAY|THURSDAY|FRIDAY|SATURDAY|SUNDAY") String day,
                  @NotNull LocalTime opensAt, @NotNull LocalTime closesAt) {}

    record ExceptionDay(@NotNull LocalDate date, @NotNull Boolean closed, LocalTime opensAt, LocalTime closesAt) {}

    void validate() {
        Set<LocalDate> dates = new HashSet<>();
        for (ExceptionDay day : exceptions) {
            if (!dates.add(day.date())) throw new IllegalArgumentException("Informe cada data de exceção apenas uma vez");
            if (day.closed()) {
                if (day.opensAt() != null || day.closesAt() != null) {
                    throw new IllegalArgumentException("Uma exceção fechada não aceita horários");
                }
            } else {
                validateInterval(day.opensAt(), day.closesAt());
            }
        }
        for (Window interval : weekly) validateInterval(interval.opensAt(), interval.closesAt());
    }

    boolean isOpen(LocalDate date, LocalTime time) {
        Optional<ExceptionDay> exception = exceptionOn(date);
        if (exception.isPresent()) {
            ExceptionDay day = exception.get();
            return !day.closed() && startsToday(day.opensAt(), day.closesAt(), time);
        }
        if (weekly.stream().anyMatch(window -> matches(window, date.getDayOfWeek())
                && startsToday(window.opensAt(), window.closesAt(), time))) return true;

        if (LocalDate.MIN.equals(date)) return false;
        LocalDate previous = date.minusDays(1);
        return exceptionOn(previous).map(day -> !day.closed() && spills(day.opensAt(), day.closesAt(), time))
            .orElseGet(() -> weekly.stream().anyMatch(window -> matches(window, previous.getDayOfWeek())
                && spills(window.opensAt(), window.closesAt(), time)));
    }

    private Optional<ExceptionDay> exceptionOn(LocalDate date) {
        return exceptions.stream().filter(entry -> entry.date().equals(date)).findFirst();
    }

    private static boolean matches(Window window, DayOfWeek day) {
        return day.name().equals(window.day());
    }

    private static void validateInterval(LocalTime start, LocalTime end) {
        if (start == null || end == null || start.getSecond() != 0 || end.getSecond() != 0
                || start.getNano() != 0 || end.getNano() != 0 || (start.equals(end) && !start.equals(LocalTime.MIDNIGHT))) {
            throw new IllegalArgumentException("Informe horários distintos em horas e minutos ou 00:00–00:00 para o dia inteiro");
        }
    }

    private static boolean startsToday(LocalTime start, LocalTime end, LocalTime time) {
        return !time.isBefore(start) && (!end.isAfter(start) || time.isBefore(end));
    }

    private static boolean spills(LocalTime start, LocalTime end, LocalTime time) {
        return end.isBefore(start) && time.isBefore(end);
    }
}
