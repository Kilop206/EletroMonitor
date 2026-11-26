package org.eletromonitor.installations;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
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
@RequestMapping("/api/organizations/{organization}/installations")
class InstallationController {
    private final InstallationService installations;

    InstallationController(InstallationService installations) {
        this.installations = installations;
    }

    record Metadata(@NotBlank @Size(max = 160) String name,
                    @Pattern(regexp = "SCHOOL|UNIVERSITY|RESIDENTIAL|OFFICE|COMMERCIAL|INDUSTRIAL|LABORATORY|MIXED|OTHER") String unitKind,
                    @DecimalMin("0") @Digits(integer = 11, fraction = 3) BigDecimal capacityWatts,
                    @DecimalMin(value = "0", inclusive = false) @Digits(integer = 10, fraction = 2) BigDecimal areaM2,
                    @Min(0) Integer occupancyCapacity) {}
    record Create(@NotBlank @Size(max = 16) String type, UUID parentId, @NotNull @Valid Metadata details) {}
    record Update(@Positive long version, @NotNull @Valid Metadata details) {}
    record ScheduleUpdate(@Positive long version, @JsonProperty(value = "schedule", required = true) @Valid OperatingSchedule schedule) {}

    @GetMapping
    List<InstallationRepository.Node> list(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization,
            @RequestParam(required = false) UUID parentId, @RequestParam(defaultValue = "false") boolean includeArchived,
            @RequestParam(defaultValue = "0") @Min(0) int offset, @RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit) {
        return installations.children(subject(jwt), organization, parentId, includeArchived, offset, limit);
    }

    @GetMapping("/{id}")
    InstallationRepository.Details get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization, @PathVariable UUID id) {
        return installations.get(subject(jwt), organization, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    InstallationRepository.Details create(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization,
            @Valid @RequestBody Create body) {
        return installations.create(subject(jwt), organization, body);
    }

    @PutMapping("/{id}")
    InstallationRepository.Details update(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization,
            @PathVariable UUID id, @Valid @RequestBody Update body) {
        return installations.update(subject(jwt), organization, id, body);
    }

    @DeleteMapping("/{id}")
    InstallationRepository.Details archive(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization,
            @PathVariable UUID id, @RequestParam @Positive long version) {
        return installations.setArchived(subject(jwt), organization, id, version, true);
    }

    @PostMapping("/{id}/restore")
    InstallationRepository.Details restore(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization,
            @PathVariable UUID id, @RequestParam @Positive long version) {
        return installations.setArchived(subject(jwt), organization, id, version, false);
    }

    @PutMapping("/{id}/schedule")
    InstallationRepository.Details schedule(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization,
            @PathVariable UUID id, @Valid @RequestBody ScheduleUpdate body) {
        return installations.setSchedule(subject(jwt), organization, id, body);
    }

    @GetMapping("/{id}/schedule-status")
    InstallationService.ScheduleStatus scheduleStatus(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization,
            @PathVariable UUID id, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime at) {
        return installations.scheduleStatus(subject(jwt), organization, id, at == null ? OffsetDateTime.now() : at);
    }

    @GetMapping("/{id}/history")
    List<InstallationRepository.Revision> history(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization,
            @PathVariable UUID id, @RequestParam(defaultValue = "0") @Min(0) int offset,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit) {
        return installations.history(subject(jwt), organization, id, offset, limit);
    }

    private static UUID subject(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
