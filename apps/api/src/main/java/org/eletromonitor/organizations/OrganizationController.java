package org.eletromonitor.organizations;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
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
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/organizations")
class OrganizationController {
    private final OrganizationService organizations;

    OrganizationController(OrganizationService organizations) {
        this.organizations = organizations;
    }

    record OrganizationInput(@NotBlank @Size(max = 160) String name, @NotBlank @Size(max = 100) String timezone) {}
    record RoleInput(@NotBlank @Size(max = 30) String role) {
        OrganizationRole toRole() {
            try {
                return OrganizationRole.valueOf(role);
            } catch (IllegalArgumentException exception) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Papel inválido");
            }
        }
    }

    @GetMapping
    List<OrganizationService.View> list(@AuthenticationPrincipal Jwt principal, @RequestParam(defaultValue = "0") @Min(0) int offset,
                                        @RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit) {
        return organizations.list(actor(principal), offset, limit);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    OrganizationService.View create(@AuthenticationPrincipal Jwt principal, @Valid @RequestBody OrganizationInput input) {
        return organizations.create(actor(principal), input.name(), input.timezone());
    }

    @GetMapping("/{organization}")
    OrganizationService.View get(@AuthenticationPrincipal Jwt principal, @PathVariable UUID organization) {
        return organizations.requireMembership(actor(principal), organization);
    }

    @PutMapping("/{organization}")
    OrganizationService.View update(@AuthenticationPrincipal Jwt principal, @PathVariable UUID organization,
                                    @Valid @RequestBody OrganizationInput input) {
        return organizations.update(actor(principal), organization, input.name(), input.timezone());
    }

    @GetMapping("/{organization}/members")
    List<OrganizationService.Member> members(@AuthenticationPrincipal Jwt principal, @PathVariable UUID organization,
                                            @RequestParam(defaultValue = "0") @Min(0) int offset,
                                            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit) {
        return organizations.members(actor(principal), organization, offset, limit);
    }

    @PutMapping("/{organization}/members/{user}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setRole(@AuthenticationPrincipal Jwt principal, @PathVariable UUID organization, @PathVariable UUID user,
                 @Valid @RequestBody RoleInput role) {
        organizations.setRole(actor(principal), organization, user, role.toRole());
    }

    @DeleteMapping("/{organization}/members/{user}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal Jwt principal, @PathVariable UUID organization, @PathVariable UUID user) {
        organizations.remove(actor(principal), organization, user);
    }

    @GetMapping("/{organization}/activity")
    List<OrganizationService.Event> activity(@AuthenticationPrincipal Jwt principal, @PathVariable UUID organization,
                                            @RequestParam(defaultValue = "0") @Min(0) int offset,
                                            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit) {
        return organizations.activity(actor(principal), organization, offset, limit);
    }

    private static UUID actor(Jwt principal) {
        return UUID.fromString(principal.getSubject());
    }
}
