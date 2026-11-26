package org.eletromonitor;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class EletroMonitorApplication {
    public static void main(String[] args) {
        SpringApplication.run(EletroMonitorApplication.class, args);
    }
}
