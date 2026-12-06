package cl.duocuc.usuarios.service;

import cl.duocuc.usuarios.dto.RestablecerContrasenaRequest;
import cl.duocuc.usuarios.model.Usuario;
import cl.duocuc.usuarios.repository.UsuarioRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Async;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class RecuperacionContrasenaService {

    private static final Duration VIGENCIA = Duration.ofMinutes(10);
    private static final Duration ESPERA = Duration.ofMinutes(1);
    private static final int MAX_INTENTOS = 5;
    private static final int MAX_BYTES_BCRYPT = 72;
    private static final SecureRandom ALEATORIO = new SecureRandom();

    private final UsuarioRepository repositorio;
    private final PasswordEncoder passwordEncoder;
    private final CorreoRecuperacionService correoService;

    public void validarSolicitud(String correo) {
        if (correo == null || correo.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El correo es obligatorio");
        }
        if (!correoService.disponible()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "La recuperación por correo no está disponible");
        }
    }

    @Async("tareasRecuperacion")
    @Transactional
    public void solicitar(String correo) {
        Usuario usuario = repositorio.buscarPorCorreoParaRecuperacion(correo.strip()).orElse(null);
        if (usuario == null) {
            return;
        }
        Instant ahora = Instant.now();
        Instant vence = usuario.getCodigoRecuperacionVence();
        if (vence != null && ahora.isBefore(vence.minus(VIGENCIA).plus(ESPERA))) {
            return;
        }

        String codigo = String.format(Locale.ROOT, "%06d", ALEATORIO.nextInt(1_000_000));
        String hash = passwordEncoder.encode(codigo);
        usuario.setCodigoRecuperacionVence(ahora.plus(VIGENCIA));
        usuario.setIntentosRecuperacion(0);
        usuario.setCodigoRecuperacionHash(null);
        if (correoService.enviar(usuario.getCorreo(), codigo)) {
            usuario.setCodigoRecuperacionHash(hash);
        }
        repositorio.save(usuario);
    }

    @Transactional
    public boolean restablecer(RestablecerContrasenaRequest datos) {
        if (datos.correo() == null || datos.correo().isBlank()
                || datos.codigo() == null || !datos.codigo().matches("[0-9]{6}")) {
            return false;
        }
        Usuario usuario = repositorio.buscarPorCorreoParaRecuperacion(datos.correo().strip()).orElse(null);
        if (usuario == null || usuario.getCodigoRecuperacionHash() == null
                || !Instant.now().isBefore(usuario.getCodigoRecuperacionVence())) {
            return false;
        }
        if (!passwordEncoder.matches(datos.codigo(), usuario.getCodigoRecuperacionHash())) {
            registrarIntentoFallido(usuario);
            return false;
        }

        ValidadorContrasena.validar(datos.nueva());
        if (datos.nueva().getBytes(StandardCharsets.UTF_8).length > MAX_BYTES_BCRYPT) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La contraseña no puede superar 72 bytes");
        }
        usuario.setContrasena(passwordEncoder.encode(datos.nueva()));
        usuario.setCodigoRecuperacionHash(null);
        usuario.setIntentosRecuperacion(0);
        repositorio.save(usuario);
        return true;
    }

    private void registrarIntentoFallido(Usuario usuario) {
        int intentos = usuario.getIntentosRecuperacion() + 1;
        usuario.setIntentosRecuperacion(intentos);
        if (intentos >= MAX_INTENTOS) {
            usuario.setCodigoRecuperacionHash(null);
        }
        repositorio.save(usuario);
    }
}
