package org.eletromonitor.energy;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/organizations/{organization}/energy")
class EnergyController {
    private final EnergyService energy;
    private final EnergyConfiguration configuration;

    EnergyController(EnergyService energy, EnergyConfiguration configuration) {
        this.energy = energy;
        this.configuration = configuration;
    }

    record NewTariff(@NotNull OffsetDateTime effectiveAt,
                     @NotNull @DecimalMin("0") @Digits(integer = 6, fraction = 6) BigDecimal ratePerKwh,
                     @NotNull @Pattern(regexp = "[A-Z]{3}") String currency) {}
    record SelectMeter(@NotNull UUID deviceId) {}

    @GetMapping("/summary")
    EnergyService.Summary summary(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @RequestParam(required = false) UUID installationId, @RequestParam(required = false) UUID deviceId,
            @RequestParam(defaultValue = "TOTAL") EnergyCalculation.Grouping grouping,
            @RequestParam(defaultValue = "300") @Min(1) @Max(3600) int maxGapSeconds) {
        return energy.summarize(actor(jwt), organization, installationId, deviceId, from, to, grouping, maxGapSeconds);
    }

    @GetMapping("/tariffs")
    List<EnergyConfiguration.TariffVersion> tariffs(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization,
            @RequestParam(defaultValue = "0") @Min(0) int offset, @RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit) {
        return configuration.tariffs(actor(jwt), organization, offset, limit);
    }

    @PostMapping("/tariffs")
    @ResponseStatus(HttpStatus.CREATED)
    EnergyConfiguration.TariffVersion addTariff(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization,
            @Valid @RequestBody NewTariff tariff) {
        return configuration.addTariff(actor(jwt), organization, tariff.effectiveAt(), tariff.ratePerKwh(), tariff.currency());
    }

    @GetMapping("/reference-meters")
    List<EnergyConfiguration.Reference> references(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization,
            @RequestParam(defaultValue = "0") @Min(0) int offset, @RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit) {
        return configuration.references(actor(jwt), organization, offset, limit);
    }

    @PutMapping("/reference-meters/{installation}")
    EnergyConfiguration.Reference designate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization,
            @PathVariable UUID installation, @Valid @RequestBody SelectMeter selection) {
        return configuration.designate(actor(jwt), organization, installation, selection.deviceId());
    }

    @DeleteMapping("/reference-meters/{installation}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeReference(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization, @PathVariable UUID installation) {
        configuration.removeReference(actor(jwt), organization, installation);
    }

    private static UUID actor(Jwt jwt) { return UUID.fromString(jwt.getSubject()); }
}
