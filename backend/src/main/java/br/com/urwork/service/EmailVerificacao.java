package br.com.urwork.service;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class EmailVerificacao {
    private final ObjectProvider<JavaMailSender> smtp;
    private final String remetente;

    EmailVerificacao(ObjectProvider<JavaMailSender> smtp,
                     @Value("${URWORK_SMTP_FROM:${spring.mail.username:}}") String remetente) {
        this.smtp = smtp;
        this.remetente = remetente;
    }

    void enviar(String endereco, String codigo) {
        JavaMailSender sender = smtp.getIfAvailable();
        if (sender == null || remetente.isBlank()) throw indisponivel();
        var mensagem = new SimpleMailMessage();
        mensagem.setFrom(remetente);
        mensagem.setTo(endereco);
        mensagem.setSubject("Verificação de e-mail do UrWork");
        mensagem.setText("Seu código de verificação do UrWork é " + codigo + ". Ele é válido por 10 minutos.");
        try {
            sender.send(mensagem);
        } catch (MailException ex) {
            throw indisponivel();
        }
    }

    private static ResponseStatusException indisponivel() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
    }
}
