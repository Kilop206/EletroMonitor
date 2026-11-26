package org.eletromonitor.energy;

import java.math.BigDecimal;
import java.time.Instant;

import org.eletromonitor.telemetry.EnergyReadings.Reading;

import static java.math.MathContext.DECIMAL128;

final class Electrical {
    enum Source { REPORTED, DERIVED, ESTIMATED }

    record Assumptions(BigDecimal nominalVoltage, BigDecimal assumedPowerFactor) {}
    record Sample(Instant eventAt, BigDecimal voltage, BigDecimal current, BigDecimal powerFactor,
                  BigDecimal activePower, Source activePowerSource, BigDecimal apparentPower, Source apparentPowerSource,
                  BigDecimal reactivePower, BigDecimal energyTotalKwh, Assumptions assumptions) {}

    private Electrical() {}

    static Sample normalize(Reading reading) {
        BigDecimal apparent = reading.apparentPower();
        Source apparentSource = reported(apparent, reading.estimated());
        if (apparent == null && reading.current() != null) {
            BigDecimal voltage = reading.voltage() != null ? reading.voltage() : reading.nominalVoltage();
            if (voltage != null) {
                apparent = voltage.multiply(reading.current(), DECIMAL128);
                apparentSource = reading.estimated() || reading.voltage() == null ? Source.ESTIMATED : Source.DERIVED;
            }
        }
        BigDecimal active = reading.activePower();
        Source activeSource = reported(active, reading.estimated());
        if (active == null && apparent != null) {
            BigDecimal factor = reading.powerFactor() != null ? reading.powerFactor() : reading.assumedPowerFactor();
            if (factor != null) {
                active = apparent.multiply(factor, DECIMAL128);
                activeSource = apparentSource == Source.ESTIMATED || reading.powerFactor() == null ? Source.ESTIMATED : Source.DERIVED;
            }
        }
        var assumptions = reading.nominalVoltage() == null ? null
            : new Assumptions(reading.nominalVoltage(), reading.assumedPowerFactor());
        return new Sample(reading.at(), reading.voltage(), reading.current(), reading.powerFactor(), active, activeSource,
            apparent, apparentSource, reading.reactivePower(), reading.counterKwh(), assumptions);
    }

    private static Source reported(BigDecimal value, boolean estimated) {
        return value == null ? null : estimated ? Source.ESTIMATED : Source.REPORTED;
    }
}
