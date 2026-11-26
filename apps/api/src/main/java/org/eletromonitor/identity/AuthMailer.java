package org.eletromonitor.identity;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class AuthMailer {
    private final ObjectProvider<JavaMailSender> sender;
    private final AuthSettings settings;
    private final String host;

    AuthMailer(ObjectProvider<JavaMailSender> sender, AuthSettings settings, @Value("${spring.mail.host}") String host) {
        this.sender = sender;
        this.settings = settings;
        this.host = host;
    }

    void requireDelivery() {
        if (host.isBlank() || settings.mailFrom().isBlank() || sender.getIfAvailable() == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Envio de e-mail indisponível");
        }
    }

    void send(String recipient, boolean registration, String token) {
        String path = registration ? "/confirmar" : "/nova-senha";
        String link = settings.publicUrl().resolve(path) + "#" + token;
        var message = new SimpleMailMessage();
        message.setFrom(settings.mailFrom());
        message.setTo(recipient);
        message.setSubject(registration ? "Confirme seu cadastro no EletroMonitor" : "Redefinição de senha no EletroMonitor");
        message.setText("Abra o link para continuar. Ele expira em 30 minutos.\n\n" + link
            + "\n\nSe você não solicitou esta ação, ignore esta mensagem.");
        sender.getObject().send(message);
    }
}
