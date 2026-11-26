package org.eletromonitor.energy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;

import org.eletromonitor.telemetry.EnergyReadings.Reading;

import static java.math.BigDecimal.ZERO;
import static java.math.MathContext.DECIMAL128;

final class EnergyCalculation {
    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    private static final BigDecimal WATT_SECONDS_PER_KWH = BigDecimal.valueOf(3600000);
    private final Instant from;
    private final Instant to;
    private final Duration maxGap;
    private final ZoneId zone;
    private final int meterCount;
    private final NavigableMap<Instant, Tariff> tariffs = new TreeMap<>();
    private final NavigableMap<Instant, Tariff> applied = new TreeMap<>();
    private final NavigableMap<Instant, Totals> buckets = new TreeMap<>();
    private final Totals total;

    enum Grouping { TOTAL, HOUR, DAY, MONTH }

    record Tariff(UUID id, Instant effectiveAt, BigDecimal ratePerKwh, String currency) {}
    record Result(BigDecimal energyKwh, BigDecimal measuredKwh, BigDecimal estimatedKwh, BigDecimal counterKwh,
                  BigDecimal integratedKwh, BigDecimal variableCost, BigDecimal unpricedEnergyKwh,
                  BigDecimal expectedMeterSeconds, BigDecimal coveredMeterSeconds, BigDecimal pricedMeterSeconds,
                  BigDecimal coverage, boolean complete) {}
    record Bucket(OffsetDateTime from, OffsetDateTime to, Result result, ElectricalStatistics.Snapshot electrical) {}

    EnergyCalculation(Instant from, Instant to, Duration maxGap, ZoneId zone, Grouping grouping,
                      int meterCount, List<Tariff> tariffVersions) {
        this.from = from;
        this.to = to;
        this.maxGap = maxGap;
        this.zone = zone;
        this.meterCount = meterCount;
        tariffVersions.forEach(tariff -> tariffs.put(tariff.effectiveAt(), tariff));
        this.total = new Totals(to);
        if (grouping != Grouping.TOTAL) {
            for (Instant cursor = from; cursor.isBefore(to); ) {
                Instant end = earliest(nextBoundary(cursor, zone, grouping), to);
                buckets.put(cursor, new Totals(end));
                cursor = end;
            }
        }
    }

    Result total() { return total.result(from, meterCount); }
    List<Tariff> appliedTariffs() { return List.copyOf(applied.values()); }
    String currency() { return tariffs.isEmpty() ? null : tariffs.firstEntry().getValue().currency(); }

    List<Bucket> buckets() {
        return buckets.entrySet().stream().map(entry -> new Bucket(entry.getKey().atZone(zone).toOffsetDateTime(),
            entry.getValue().end.atZone(zone).toOffsetDateTime(), entry.getValue().result(entry.getKey(), meterCount),
            entry.getValue().electrical.snapshot())).toList();
    }

    Series series(UUID installation, boolean scoped) { return new Series(installation, scoped); }

    final class Series {
        private final UUID installation;
        private final boolean scoped;
        private final Totals meterTotal = new Totals(to);
        private Reading previous;
        private Electrical.Sample previousPower;
        private Electrical.Sample latest;
        private Electrical.Sample latestActive;
        private int samples;
        private int counterResets;

        private Series(UUID installation, boolean scoped) {
            this.installation = installation;
            this.scoped = scoped;
        }

        Electrical.Sample latest() { return latest; }
        Electrical.Sample latestActive() { return latestActive; }
        int samples() { return samples; }
        int counterResets() { return counterResets; }
        Result result() { return meterTotal.result(from, 1); }
        ElectricalStatistics.Snapshot electrical() { return meterTotal.electrical.snapshot(); }

        void accept(Reading reading) {
            if (reading.restart()) {
                if (previous != null && belongs(previous) && belongs(reading) && within(reading.at())) counterResets++;
                previous = null;
                previousPower = null;
                return;
            }
            if (previous != null && !reading.at().isAfter(previous.at())) return;
            Electrical.Sample power = Electrical.normalize(reading);
            if (belongs(reading) && within(reading.at())) {
                latest = power;
                if (power.activePower() != null) latestActive = power;
                samples++;
                meterTotal.electrical.observe(power);
                if (!buckets.isEmpty()) buckets.floorEntry(reading.at()).getValue().electrical.observe(power);
            }
            if (previous != null && belongs(reading) && Objects.equals(previous.installationId(), reading.installationId())) {
                accumulate(previous, reading, previousPower, power);
            }
            previous = reading;
            previousPower = power;
        }

        private boolean belongs(Reading reading) { return !scoped || installation.equals(reading.installationId()); }

        private void accumulate(Reading left, Reading right, Electrical.Sample a, Electrical.Sample b) {
            Instant start = left.at().isBefore(from) ? from : left.at();
            Instant end = earliest(right.at(), to);
            if (!start.isBefore(end)) return;
            BigDecimal delta = left.counterKwh() != null && right.counterKwh() != null
                ? right.counterKwh().subtract(left.counterKwh()) : null;
            if (delta != null && delta.signum() < 0) {
                counterResets++;
                return;
            }
            Duration elapsed = Duration.between(left.at(), right.at());
            if (elapsed.compareTo(maxGap) > 0 || (delta == null && (a.activePower() == null || b.activePower() == null))) return;
            boolean estimated = left.estimated() || right.estimated() || (delta == null
                && (a.activePowerSource() == Electrical.Source.ESTIMATED || b.activePowerSource() == Electrical.Source.ESTIMATED));
            addInterval(left.at(), seconds(elapsed), a.activePower(), b.activePower(), delta, estimated, start, end, meterTotal);
        }
    }

    private void addInterval(Instant origin, BigDecimal intervalSeconds, BigDecimal a, BigDecimal b, BigDecimal counter,
                             boolean estimated, Instant start, Instant end, Totals meter) {
        for (Instant cursor = start; cursor.isBefore(end); ) {
            Totals bucket = buckets.isEmpty() ? null : buckets.floorEntry(cursor).getValue();
            var tariffEntry = tariffs.floorEntry(cursor);
            Instant nextTariff = tariffs.higherKey(cursor);
            Tariff tariff = tariffEntry == null ? null : tariffEntry.getValue();
            Instant finish = bucket == null ? end : earliest(end, bucket.end);
            if (nextTariff != null) finish = earliest(finish, nextTariff);
            BigDecimal duration = seconds(Duration.between(cursor, finish));
            BigDecimal kwh = counter != null ? counter.multiply(duration, DECIMAL128).divide(intervalSeconds, DECIMAL128)
                : positiveArea(interpolate(a, b, origin, cursor, intervalSeconds),
                    interpolate(a, b, origin, finish, intervalSeconds), duration).divide(WATT_SECONDS_PER_KWH, DECIMAL128);
            total.add(kwh, duration, estimated, counter != null, tariff);
            meter.add(kwh, duration, estimated, counter != null, tariff);
            if (bucket != null) bucket.add(kwh, duration, estimated, counter != null, tariff);
            if (tariff != null) applied.put(tariff.effectiveAt(), tariff);
            cursor = finish;
        }
    }

    private boolean within(Instant instant) { return !instant.isBefore(from) && instant.isBefore(to); }

    private static BigDecimal interpolate(BigDecimal a, BigDecimal b, Instant origin, Instant at, BigDecimal length) {
        BigDecimal fraction = seconds(Duration.between(origin, at)).divide(length, DECIMAL128);
        return a.add(b.subtract(a).multiply(fraction, DECIMAL128), DECIMAL128);
    }

    private static BigDecimal positiveArea(BigDecimal a, BigDecimal b, BigDecimal duration) {
        if (a.signum() <= 0 && b.signum() <= 0) return ZERO;
        if (a.signum() >= 0 && b.signum() >= 0) return a.add(b).multiply(duration, DECIMAL128).divide(TWO, DECIMAL128);
        BigDecimal positive = a.max(b);
        BigDecimal fraction = positive.divide(a.subtract(b).abs(), DECIMAL128);
        return positive.multiply(duration, DECIMAL128).multiply(fraction, DECIMAL128).divide(TWO, DECIMAL128);
    }

    private static Instant nextBoundary(Instant instant, ZoneId zone, Grouping grouping) {
        var local = instant.atZone(zone);
        return switch (grouping) {
            case DAY -> local.toLocalDate().plusDays(1).atStartOfDay(zone).toInstant();
            case MONTH -> local.toLocalDate().withDayOfMonth(1).plusMonths(1).atStartOfDay(zone).toInstant();
            case HOUR -> {
                var next = local.toLocalDateTime().truncatedTo(ChronoUnit.HOURS).plusHours(1);
                var boundary = ZonedDateTime.ofLocal(next, zone, local.getOffset()).toInstant();
                var transition = zone.getRules().nextTransition(instant);
                yield transition == null ? boundary : earliest(boundary, transition.getInstant());
            }
            case TOTAL -> throw new IllegalArgumentException("O total usa a janela completa");
        };
    }

    private static Instant earliest(Instant a, Instant b) { return a.isBefore(b) ? a : b; }
    private static BigDecimal seconds(Duration duration) {
        return BigDecimal.valueOf(duration.getSeconds()).add(BigDecimal.valueOf(duration.getNano(), 9));
    }

    private static final class Totals {
        private final Instant end;
        private final ElectricalStatistics electrical = new ElectricalStatistics();
        private BigDecimal energy = ZERO;
        private BigDecimal estimated = ZERO;
        private BigDecimal counter = ZERO;
        private BigDecimal cost = ZERO;
        private BigDecimal unpriced = ZERO;
        private BigDecimal covered = ZERO;
        private BigDecimal priced = ZERO;

        private Totals(Instant end) { this.end = end; }

        private void add(BigDecimal kwh, BigDecimal duration, boolean isEstimated, boolean fromCounter, Tariff tariff) {
            energy = energy.add(kwh, DECIMAL128);
            covered = covered.add(duration);
            if (isEstimated) estimated = estimated.add(kwh, DECIMAL128);
            if (fromCounter) counter = counter.add(kwh, DECIMAL128);
            if (tariff == null) {
                unpriced = unpriced.add(kwh, DECIMAL128);
            } else {
                priced = priced.add(duration);
                cost = cost.add(kwh.multiply(tariff.ratePerKwh(), DECIMAL128), DECIMAL128);
            }
        }

        private Result result(Instant start, int meters) {
            BigDecimal expected = seconds(Duration.between(start, end)).multiply(BigDecimal.valueOf(meters));
            boolean hasData = covered.signum() > 0;
            return new Result(output(energy, hasData), output(energy.subtract(estimated), hasData), output(estimated, hasData),
                output(counter, hasData), output(energy.subtract(counter), hasData), output(cost, priced.signum() > 0),
                output(unpriced, hasData), expected.stripTrailingZeros(), covered.stripTrailingZeros(), priced.stripTrailingZeros(),
                expected.signum() == 0 ? null : covered.divide(expected, 6, RoundingMode.HALF_UP),
                expected.signum() > 0 && expected.compareTo(covered) == 0);
        }

        private static BigDecimal output(BigDecimal value, boolean available) {
            return available ? value.setScale(9, RoundingMode.HALF_UP).stripTrailingZeros() : null;
        }
    }
}
