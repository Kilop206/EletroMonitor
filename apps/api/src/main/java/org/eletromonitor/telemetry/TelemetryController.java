package org.eletromonitor.telemetry;

import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/organizations/{organization}/devices/{device}")
class TelemetryController {
    private final TelemetryStore store;

    TelemetryController(TelemetryStore store) { this.store = store; }

    @GetMapping("/telemetry")
    TelemetryStore.Page history(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization, @PathVariable UUID device,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @RequestParam(defaultValue = "telemetry") String channel,
            @RequestParam(required = false) @Size(max = 128) String before,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit) {
        return store.history(UUID.fromString(jwt.getSubject()), organization, device, channel, from, to, before, limit);
    }

    @GetMapping("/presence")
    TelemetryStore.Presence presence(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization, @PathVariable UUID device) {
        return store.presence(UUID.fromString(jwt.getSubject()), organization, device);
    }
}
