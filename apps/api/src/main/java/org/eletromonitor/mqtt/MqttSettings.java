package org.eletromonitor.mqtt;

import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("eletromonitor.mqtt")
public record MqttSettings(boolean enabled, String brokerUri, String publicHost, int publicPort, Path caFile,
                           Path adminPasswordFile, Path ingestionPasswordFile) {}
