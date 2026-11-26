package org.eletromonitor.devices;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
@RequestMapping("/api/organizations/{organization}/devices")
class DeviceController {
    private final DeviceService devices;

    DeviceController(DeviceService devices) { this.devices = devices; }

    record Create(@NotBlank @Pattern(regexp = "[A-Z0-9][A-Z0-9_-]{0,47}") String deviceId,
                  @NotBlank @Size(max = 120) String name, UUID installationId) {}
    record Update(@Positive long version, @NotBlank @Size(max = 120) String name, UUID installationId) {}
    record Version(@Positive long version) {}

    @GetMapping
    List<DeviceService.Device> list(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization,
            @RequestParam(defaultValue = "0") @Min(0) int offset, @RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit) {
        return devices.list(actor(jwt), organization, offset, limit);
    }

    @GetMapping("/settings")
    DeviceService.Settings settings(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization) {
        return devices.settings(actor(jwt), organization);
    }

    @GetMapping("/installation-options")
    List<DeviceService.Target> options(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization,
            @RequestParam(defaultValue = "") @Size(max = 160) String search) {
        return devices.installations(actor(jwt), organization, search);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    DeviceService.Device create(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization, @Valid @RequestBody Create input) {
        return devices.create(actor(jwt), organization, input.deviceId(), input.name(), input.installationId());
    }

    @GetMapping("/{id}")
    DeviceService.Device get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization, @PathVariable UUID id) {
        return devices.get(actor(jwt), organization, id);
    }

    @PutMapping("/{id}")
    DeviceService.Device update(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization, @PathVariable UUID id,
            @Valid @RequestBody Update input) {
        return devices.update(actor(jwt), organization, id, input.version(), input.name(), input.installationId());
    }

    @GetMapping("/{id}/connection")
    DeviceService.Connection connection(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization, @PathVariable UUID id) {
        return devices.connection(actor(jwt), organization, id);
    }

    @PostMapping("/{id}/credentials")
    ResponseEntity<DeviceService.Credentials> issue(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization,
            @PathVariable UUID id, @Valid @RequestBody Version request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(devices.issue(actor(jwt), organization, id, request.version()));
    }

    @DeleteMapping("/{id}/credentials")
    DeviceService.Device revoke(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organization,
            @PathVariable UUID id, @RequestParam @Positive long version) {
        return devices.revoke(actor(jwt), organization, id, version);
    }

    private static UUID actor(Jwt jwt) { return UUID.fromString(jwt.getSubject()); }
}
