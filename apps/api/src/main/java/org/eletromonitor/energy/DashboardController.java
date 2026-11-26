package org.eletromonitor.energy;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.Size;
import org.eletromonitor.organizations.OrganizationService;
import org.eletromonitor.telemetry.DashboardPresence;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/organizations/{organization}/energy/dashboard")
class DashboardController {
    private final EnergyService energy;
    private final OrganizationService organizations;
    private final DashboardPresence presence;
    private final DashboardProjection projection;

    DashboardController(EnergyService energy, OrganizationService organizations, DashboardPresence presence,
                        DashboardProjection projection) {
        this.energy = energy;
        this.organizations = organizations;
        this.presence = presence;
        this.projection = projection;
    }

    record Report(EnergyService.Summary current, EnergyService.Summary previous, boolean comparisonLimited,
                  DashboardPresence.Snapshot presence, List<DashboardProjection.Place> places) {}

    @GetMapping
    Report report(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate through,
            @RequestParam(required = false) UUID installationId, @RequestParam(required = false) UUID deviceId,
            @RequestParam(defaultValue = "DAY") EnergyCalculation.Grouping grouping,
            @RequestParam(defaultValue = "false") boolean compare) {
        UUID actor = UUID.fromString(jwt.getSubject());
        ZoneId zone = ZoneId.of(organizations.requireMembership(actor, organization).timezone());
        var now = java.time.ZonedDateTime.now(zone);
        if (from.isAfter(through) || from.getYear() < 1901 || through.isAfter(now.toLocalDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Período inválido");
        }
        var start = from.atStartOfDay(zone).toOffsetDateTime();
        var end = through.equals(now.toLocalDate()) ? now.toOffsetDateTime() : through.plusDays(1).atStartOfDay(zone).toOffsetDateTime();
        var current = energy.summarize(actor, organization, installationId, deviceId, start, end, grouping, 300);
        EnergyService.Summary previous = null;
        boolean limited = false;
        if (compare) {
            var days = ChronoUnit.DAYS.between(from, through) + 1;
            try {
                previous = energy.summarize(actor, organization, installationId, deviceId,
                    from.minusDays(days).atStartOfDay(zone).toOffsetDateTime(),
                    end.atZoneSameInstant(zone).minusDays(days).toOffsetDateTime(), grouping, 300);
            } catch (ResponseStatusException error) {
                if (error.getStatusCode() != HttpStatus.UNPROCESSABLE_CONTENT && error.getStatusCode() != HttpStatus.BAD_REQUEST) throw error;
                limited = true;
            }
        }
        return new Report(current, previous, limited, presence.read(organization, installationId, deviceId),
            projection.places(organization, current.meters()));
    }

    @GetMapping("/scopes")
    DashboardProjection.Options scopes(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization,
            @RequestParam(defaultValue = "") @Size(max = 120) String search) {
        return projection.scopes(UUID.fromString(jwt.getSubject()), organization, search);
    }
}
