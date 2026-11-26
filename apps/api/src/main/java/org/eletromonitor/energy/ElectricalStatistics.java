package org.eletromonitor.energy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

final class ElectricalStatistics {
    record Snapshot(BigDecimal averageVoltage, BigDecimal averageCurrent, BigDecimal averageActivePower,
                    BigDecimal peakActivePower, Instant peakAt, int powerSamples, int estimatedPowerSamples) {}

    private final Average voltage = new Average();
    private final Average current = new Average();
    private final Average power = new Average();
    private BigDecimal peak;
    private Instant peakAt;
    private int estimated;

    void observe(Electrical.Sample sample) {
        voltage.add(sample.voltage());
        current.add(sample.current());
        power.add(sample.activePower());
        if (sample.activePower() == null) return;
        if (sample.activePowerSource() == Electrical.Source.ESTIMATED) estimated++;
        if (peak == null || sample.activePower().compareTo(peak) > 0) {
            peak = sample.activePower();
            peakAt = sample.eventAt();
        }
    }

    Snapshot snapshot() {
        return new Snapshot(voltage.mean(), current.mean(), power.mean(), peak, peakAt, power.count, estimated);
    }

    private static final class Average {
        private BigDecimal total = BigDecimal.ZERO;
        private int count;

        private void add(BigDecimal value) {
            if (value == null) return;
            total = total.add(value);
            count++;
        }

        private BigDecimal mean() {
            return count == 0 ? null : total.divide(BigDecimal.valueOf(count), 6, RoundingMode.HALF_UP).stripTrailingZeros();
        }
    }
}
