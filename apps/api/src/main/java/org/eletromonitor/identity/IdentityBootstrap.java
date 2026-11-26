package org.eletromonitor.identity;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
class IdentityBootstrap implements ApplicationRunner {
    private final AuthSettings settings;
    private final IdentityService users;
    private final IdentityStore store;

    IdentityBootstrap(AuthSettings settings, IdentityService users, IdentityStore store) {
        this.settings = settings;
        this.users = users;
        this.store = store;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (settings.bootstrapEmail().isBlank() && settings.bootstrapPassword().isEmpty()) return;
        if (settings.bootstrapEmail().length() > 254 || !settings.bootstrapEmail().matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")
                || settings.bootstrapPassword().length() < 16 || settings.bootstrapPassword().length() > 128) {
            throw new IllegalArgumentException("Configure e-mail e senha de 16 a 128 caracteres para o bootstrap");
        }
        users.bootstrap(settings.bootstrapEmail(), settings.bootstrapPassword());
    }

    @Scheduled(initialDelayString = "PT1H", fixedDelayString = "PT1H")
    void purgeExpiredCredentials() {
        store.purgeExpiredCredentials();
    }
}
