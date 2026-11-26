package org.eletromonitor.telemetry;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("eletromonitor.telemetry")
record TelemetrySettings(@NotNull Mode mode, @Min(1) @Max(3650) int retentionDays) {
    enum Mode { PRODUCTION, DEMO }

    boolean simulated() { return mode == Mode.DEMO; }
}
