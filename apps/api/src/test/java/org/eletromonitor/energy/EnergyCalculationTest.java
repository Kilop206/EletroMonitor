package org.eletromonitor.energy;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.eletromonitor.energy.EnergyCalculation.Grouping;
import org.eletromonitor.energy.EnergyCalculation.Tariff;
import org.eletromonitor.telemetry.EnergyReadings.Reading;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EnergyCalculationTest {
    private static final Instant START = Instant.parse("2026-11-26T12:00:00Z");
    private static final UUID CIRCUIT = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final UUID OTHER = UUID.fromString("00000000-0000-4000-8000-000000000002");

    @Test
    void resolvesApparentAndActivePowerWithExplicitSources() {
        var actual = Electrical.normalize(new Reading(START, CIRCUIT, false, false, number("220"), number("2"),
            number(".8"), null, null, number("-23"), null, null, null));
        decimal("440", actual.apparentPower());
        decimal("352", actual.activePower());
        decimal("-23", actual.reactivePower());
        assertEquals(Electrical.Source.DERIVED, actual.activePowerSource());

        var currentOnly = Electrical.normalize(new Reading(START, CIRCUIT, false, false, null, number("2"),
            null, null, number("440"), null, null, null, null));
        assertNull(currentOnly.activePower());
        assertNull(currentOnly.reactivePower());

        var estimated = Electrical.normalize(estimate(0));
        decimal("440", estimated.apparentPower());
        decimal("352", estimated.activePower());
        decimal("220", estimated.assumptions().nominalVoltage());
        assertEquals(Electrical.Source.ESTIMATED, estimated.activePowerSource());
    }

    @Test
    void clipsIntegrationAndAppliesTariffChangeInsideOneInterval() {
        var calculation = calculation(15, 45, 60, Grouping.TOTAL, List.of(tariff(0, ".25"), tariff(30, ".60")));
        var series = calculation.series(CIRCUIT, true);
        series.accept(watts(0, "0", null));
        series.accept(watts(60, "7200", null));
        var result = calculation.total();
        decimal(".03", result.energyKwh());
        decimal(".03", result.integratedKwh());
        decimal(".0140625", result.variableCost());
        decimal("30", result.pricedMeterSeconds());
        assertTrue(result.complete());
        assertEquals(2, calculation.appliedTariffs().size());
    }

    @Test
    void prefersCounterAndKeepsResetsAndGapsOutOfCoverage() {
        var calculation = calculation(0, 40, 10, Grouping.TOTAL, List.of());
        var series = calculation.series(CIRCUIT, true);
        series.accept(watts(0, "100", "1"));
        series.accept(watts(5, "100", "1.2"));
        series.accept(watts(5, "100", "900"));
        series.accept(watts(10, "100", ".05"));
        series.accept(watts(15, "100", ".1"));
        series.accept(new Reading(START.plusSeconds(20), CIRCUIT, true, false, null, null,
            null, null, null, null, null, null, null));
        series.accept(watts(20, "100", ".5"));
        series.accept(watts(40, "100", "2"));
        decimal(".25", calculation.total().energyKwh());
        decimal(".25", calculation.total().counterKwh());
        decimal("10", calculation.total().coveredMeterSeconds());
        decimal(".25", calculation.total().coverage());
        assertEquals(2, series.counterResets());
        assertEquals(5, series.samples());
        assertNull(calculation.total().variableCost());
        assertFalse(calculation.total().complete());
    }

    @Test
    void billsOnlyImportedPowerAndKeepsUnpricedEnergySeparate() {
        var calculation = calculation(0, 20, 30, Grouping.TOTAL, List.of(tariff(15, "0")));
        var series = calculation.series(CIRCUIT, true);
        series.accept(watts(0, "-3600", null));
        series.accept(watts(20, "3600", null));
        var result = calculation.total();
        decimal(".005", result.energyKwh());
        decimal(".00125", result.unpricedEnergyKwh());
        decimal("0", result.variableCost());
        decimal("5", result.pricedMeterSeconds());
    }

    @Test
    void classifiesEstimatedEnergyAndRefusesToBridgeInstallationChanges() {
        var calculation = calculation(0, 30, 30, Grouping.TOTAL, List.of());
        var series = calculation.series(null, false);
        series.accept(estimate(0));
        series.accept(estimate(10));
        series.accept(new Reading(START.plusSeconds(20), OTHER, false, false, null, null,
            null, number("1000"), null, null, null, null, null));
        decimal(".000977778", calculation.total().estimatedKwh());
        decimal("10", calculation.total().coveredMeterSeconds());
        decimal("0", calculation.total().measuredKwh());
        assertFalse(calculation.total().complete());
    }

    @Test
    void keepsDistinctHoursDuringClockOverlapAndUsesActualDayDuration() {
        var from = Instant.parse("2026-10-25T00:00:00Z");
        var to = from.plus(Duration.ofHours(3));
        ZoneId paris = ZoneId.of("Europe/Paris");
        var hours = new EnergyCalculation(from, to, Duration.ofSeconds(60), paris, Grouping.HOUR, 1, List.of());
        assertEquals(3, hours.buckets().size());
        assertEquals(2, hours.buckets().get(0).from().getHour());
        assertEquals(2, hours.buckets().get(1).from().getHour());
        assertEquals(ZoneOffset.ofHours(2), hours.buckets().get(0).from().getOffset());
        assertEquals(ZoneOffset.ofHours(1), hours.buckets().get(1).from().getOffset());
        var startOfDay = Instant.parse("2026-10-24T22:00:00Z");
        var days = new EnergyCalculation(startOfDay, startOfDay.plus(Duration.ofHours(25)), Duration.ofSeconds(60),
            paris, Grouping.DAY, 1, List.of());
        assertEquals(1, days.buckets().size());
        decimal("90000", days.buckets().get(0).result().expectedMeterSeconds());
        assertNull(days.total().energyKwh());
    }

    @Test
    void reportsCoveragePerSelectedMeterAndExposesEmptyScope() {
        var two = new EnergyCalculation(START, START.plusSeconds(10), Duration.ofSeconds(30), ZoneOffset.UTC,
            Grouping.TOTAL, 2, List.of());
        var series = two.series(CIRCUIT, true);
        series.accept(watts(0, "0", null));
        series.accept(watts(10, "0", null));
        decimal("0", two.total().energyKwh());
        decimal(".5", two.total().coverage());
        var empty = new EnergyCalculation(START, START.plusSeconds(10), Duration.ofSeconds(30), ZoneOffset.UTC,
            Grouping.TOTAL, 0, List.of());
        assertNull(empty.total().coverage());
        assertNull(empty.total().energyKwh());
    }

    @Test
    void splitsThePartialHourInATimeZoneWithAHalfHourClockChange() {
        var from = Instant.parse("2026-10-03T14:30:00Z");
        var to = Instant.parse("2026-10-03T17:00:00Z");
        var calculation = new EnergyCalculation(from, to, Duration.ofSeconds(60), ZoneId.of("Australia/Lord_Howe"),
            Grouping.HOUR, 1, List.of());
        assertEquals(3, calculation.buckets().size());
        decimal("1800", calculation.buckets().get(1).result().expectedMeterSeconds());
        assertEquals(30, calculation.buckets().get(1).from().getMinute());
        assertEquals(0, calculation.buckets().get(2).from().getMinute());
    }

    private static EnergyCalculation calculation(long from, long to, long gap, Grouping grouping, List<Tariff> tariffs) {
        return new EnergyCalculation(START.plusSeconds(from), START.plusSeconds(to), Duration.ofSeconds(gap),
            ZoneOffset.UTC, grouping, 1, tariffs);
    }

    private static Tariff tariff(long from, String rate) {
        return new Tariff(UUID.randomUUID(), START.plusSeconds(from), number(rate), "BRL");
    }

    private static Reading watts(long offset, String power, String kwh) {
        return new Reading(START.plusSeconds(offset), CIRCUIT, false, false, null, null,
            null, number(power), null, null, kwh == null ? null : number(kwh), null, null);
    }

    private static Reading estimate(long offset) {
        return new Reading(START.plusSeconds(offset), CIRCUIT, false, true, null, number("2"),
            null, null, null, null, null, number("220"), number(".8"));
    }

    private static BigDecimal number(String value) { return new BigDecimal(value); }
    private static void decimal(String expected, BigDecimal actual) { assertEquals(0, number(expected).compareTo(actual)); }
}
