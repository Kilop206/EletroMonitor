package org.eletromonitor.energy;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.eletromonitor.organizations.OrganizationService;
import org.eletromonitor.telemetry.EnergyReadings;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class EnergyService {
    private static final int MAX_READINGS = 250000;
    private final OrganizationService organizations;
    private final EnergyConfiguration configuration;
    private final EnergyReadings readings;

    EnergyService(OrganizationService organizations, EnergyConfiguration configuration, EnergyReadings readings) {
        this.organizations = organizations;
        this.configuration = configuration;
        this.readings = readings;
    }

    record MeterResult(UUID deviceId, String mqttId, UUID installationId, String name, int samples,
                       int counterResets, Electrical.Sample latestSample, Electrical.Sample latestActiveSample, EnergyCalculation.Result result,
                       ElectricalStatistics.Snapshot electrical) {}
    record Summary(OffsetDateTime from, OffsetDateTime to, String timezone, EnergyCalculation.Grouping grouping,
                   boolean simulated, int maxGapSeconds, String currency, List<MeterResult> meters,
                   EnergyCalculation.Result total, List<EnergyCalculation.Bucket> buckets,
                   List<EnergyCalculation.Tariff> appliedTariffs) {}

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Summary summarize(UUID actor, UUID organization, UUID installation, UUID device, OffsetDateTime from,
                             OffsetDateTime to, EnergyCalculation.Grouping grouping, int maxGapSeconds) {
        var owner = organizations.requireMembership(actor, organization);
        int maxDays = grouping == EnergyCalculation.Grouping.HOUR ? 31 : 367;
        if ((installation != null && device != null) || !from.isBefore(to) || from.getYear() < 1900 || to.getYear() > 2200
                || Duration.between(from, to).compareTo(Duration.ofDays(maxDays)) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Seleção ou janela de cálculo inválida");
        }
        ZoneId zone = ZoneId.of(owner.timezone());
        Duration gap = Duration.ofSeconds(maxGapSeconds);
        var selected = configuration.selectMeters(organization, installation, device);
        var tariffs = configuration.applicableTariffs(organization, from, to);
        var calculation = new EnergyCalculation(from.toInstant(), to.toInstant(), gap, zone, grouping, selected.size(), tariffs);
        var meters = new ArrayList<MeterResult>();
        int[] count = {0};
        for (var meter : selected) {
            var series = calculation.series(meter.installationId(), device == null);
            readings.read(organization, meter.mqttId(), from.toInstant().minus(gap), to.toInstant().plus(gap),
                MAX_READINGS + 1 - count[0], reading -> {
                    if (++count[0] > MAX_READINGS) throw tooBroad();
                    series.accept(reading);
                });
            meters.add(new MeterResult(meter.deviceId(), meter.mqttId(), meter.installationId(), meter.name(),
                series.samples(), series.counterResets(), series.latest(), series.latestActive(), series.result(), series.electrical()));
        }
        return new Summary(from, to, owner.timezone(), grouping, readings.simulated(), maxGapSeconds, calculation.currency(),
            meters, calculation.total(), calculation.buckets(), calculation.appliedTariffs());
    }

    static ResponseStatusException tooBroad() {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "Reduza o período ou selecione um escopo menor");
    }
}
