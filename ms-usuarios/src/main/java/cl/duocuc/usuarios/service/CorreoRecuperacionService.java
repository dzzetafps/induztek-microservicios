package cl.duocuc.usuarios.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
class CorreoRecuperacionService {

    private static final Logger LOGGER = LoggerFactory.getLogger(CorreoRecuperacionService.class);

    private final JavaMailSender remitenteSmtp;
    private final String remitente;
    private final boolean configurado;

    CorreoRecuperacionService(
            ObjectProvider<JavaMailSender> remitenteSmtp,
            @Value("${app.recuperacion.remitente}") String remitente,
            @Value("${spring.mail.host}") String servidor,
            @Value("${spring.mail.username}") String usuario,
            @Value("${spring.mail.password}") String contrasena) {
        this.remitenteSmtp = remitenteSmtp.getIfAvailable();
        this.remitente = remitente;
        this.configurado = this.remitenteSmtp != null && !remitente.isBlank()
                && !servidor.isBlank() && !usuario.isBlank() && !contrasena.isEmpty();
    }

    boolean disponible() {
        return configurado;
    }

    boolean enviar(String correo, String codigo) {
        SimpleMailMessage mensaje = new SimpleMailMessage();
        mensaje.setFrom(remitente);
        mensaje.setTo(correo);
        mensaje.setSubject("Recuperación de contraseña de Induztek");
        mensaje.setText("Tu código de recuperación es " + codigo + ". Vence en 10 minutos.");
        try {
            remitenteSmtp.send(mensaje);
            return true;
        } catch (MailException error) {
            LOGGER.warn("No se pudo enviar el correo de recuperación por SMTP.");
            return false;
        }
    }
}
