package cl.duocuc.usuarios.service;

import cl.duocuc.usuarios.dto.RestablecerContrasenaRequest;
import cl.duocuc.usuarios.model.Usuario;
import cl.duocuc.usuarios.repository.UsuarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RecuperacionContrasenaServiceTest {

    private static final String CORREO = "tecnico@induztek.local";
    private static final String CODIGO = "012345";
    private static final String NUEVA = "Nueva12!";

    private UsuarioRepository repositorio;
    private PasswordEncoder encoder;
    private CorreoRecuperacionService correoService;
    private RecuperacionContrasenaService servicio;
    private Usuario usuario;

    @BeforeEach
    void preparar() {
        repositorio = mock(UsuarioRepository.class);
        encoder = mock(PasswordEncoder.class);
        correoService = mock(CorreoRecuperacionService.class);
        servicio = new RecuperacionContrasenaService(repositorio, encoder, correoService);
        usuario = Usuario.builder().correo(CORREO).contrasena("hash-anterior").build();
        when(repositorio.buscarPorCorreoParaRecuperacion(CORREO)).thenReturn(Optional.of(usuario));
        when(correoService.disponible()).thenReturn(true);
    }

    @Test
    void solicitarCodigoYGuardarSoloSuHash() {
        when(encoder.encode(anyString())).thenReturn("hash-codigo");
        when(correoService.enviar(eq(CORREO), anyString())).thenReturn(true);
        Instant antes = Instant.now();

        servicio.solicitar(CORREO);

        ArgumentCaptor<String> codigo = ArgumentCaptor.forClass(String.class);
        verify(correoService).enviar(eq(CORREO), codigo.capture());
        assertTrue(codigo.getValue().matches("[0-9]{6}"));
        verify(encoder).encode(codigo.getValue());
        assertEquals("hash-codigo", usuario.getCodigoRecuperacionHash());
        assertFalse(usuario.getCodigoRecuperacionVence().isBefore(antes.plusSeconds(600)));
        assertFalse(usuario.getCodigoRecuperacionVence().isAfter(Instant.now().plusSeconds(600)));
        verify(repositorio).save(usuario);
    }

    @Test
    void omitirCorreoInexistente() {
        String desconocido = "otro@induztek.local";
        when(repositorio.buscarPorCorreoParaRecuperacion(desconocido)).thenReturn(Optional.empty());

        assertDoesNotThrow(() -> servicio.solicitar(desconocido));

        verify(correoService, never()).enviar(anyString(), anyString());
        verifyNoInteractions(encoder);
        verify(repositorio, never()).save(any());
    }

    @Test
    void respetarEsperaEntreSolicitudes() {
        prepararCodigoVigente();
        usuario.setCodigoRecuperacionVence(Instant.now().plusSeconds(595));

        servicio.solicitar(CORREO);

        assertEquals("hash-codigo", usuario.getCodigoRecuperacionHash());
        verify(correoService, never()).enviar(anyString(), anyString());
        verify(repositorio, never()).save(any());
    }

    @Test
    void informarSiSmtpNoEstaConfiguradoAntesDeConsultarLaCuenta() {
        when(correoService.disponible()).thenReturn(false);

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class, () -> servicio.validarSolicitud(CORREO)
        );

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());
        verifyNoInteractions(repositorio, encoder);
    }

    @Test
    void dejarInactivoElCodigoSiFallaElEnvio() {
        when(encoder.encode(anyString())).thenReturn("hash-codigo");

        servicio.solicitar(CORREO);

        verify(correoService).enviar(eq(CORREO), anyString());
        assertNull(usuario.getCodigoRecuperacionHash());
        verify(repositorio).save(usuario);
    }

    @Test
    void rechazarCodigoIncorrecto() {
        prepararCodigoVigente();

        assertFalse(servicio.restablecer(new RestablecerContrasenaRequest(CORREO, "999999", NUEVA)));

        assertEquals(1, usuario.getIntentosRecuperacion());
        assertEquals("hash-anterior", usuario.getContrasena());
        verify(encoder, never()).encode(anyString());
    }

    @Test
    void anularCodigoAlQuintoIntentoIncorrecto() {
        prepararCodigoVigente();
        usuario.setIntentosRecuperacion(4);

        assertFalse(servicio.restablecer(new RestablecerContrasenaRequest(CORREO, "999999", NUEVA)));

        assertNull(usuario.getCodigoRecuperacionHash());
        verify(repositorio).save(usuario);
    }

    @Test
    void rechazarCodigoVencido() {
        prepararCodigoVigente();
        usuario.setCodigoRecuperacionVence(Instant.now().minusSeconds(1));

        assertFalse(servicio.restablecer(new RestablecerContrasenaRequest(CORREO, CODIGO, NUEVA)));

        verifyNoInteractions(encoder);
        verify(repositorio, never()).save(any());
    }

    @Test
    void rechazarRestablecimientoSoloConCorreo() {
        assertFalse(servicio.restablecer(new RestablecerContrasenaRequest(CORREO, null, NUEVA)));

        verifyNoInteractions(repositorio, encoder);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Clave1!", "clave12!", "CLAVE12!", "ClaveAB!", "Clave123"})
    void rechazarContrasenaQueIncumpleUnaRegla(String contrasena) {
        prepararCodigoVigente();
        when(encoder.matches(CODIGO, "hash-codigo")).thenReturn(true);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> servicio.restablecer(new RestablecerContrasenaRequest(CORREO, CODIGO, contrasena)));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        assertEquals("hash-codigo", usuario.getCodigoRecuperacionHash());
        verify(encoder, never()).encode(anyString());
        verify(repositorio, never()).save(any());
    }

    @Test
    void rechazarContrasenaQueSuperaLimiteDeBcrypt() {
        prepararCodigoVigente();
        when(encoder.matches(CODIGO, "hash-codigo")).thenReturn(true);
        String contrasena = NUEVA + "á".repeat(33);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> servicio.restablecer(new RestablecerContrasenaRequest(CORREO, CODIGO, contrasena)));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        assertEquals("hash-codigo", usuario.getCodigoRecuperacionHash());
        verify(encoder, never()).encode(anyString());
    }

    @Test
    void restablecerContrasenaEInvalidarCodigoParaImpedirReuso() {
        prepararCodigoVigente();
        when(encoder.matches(CODIGO, "hash-codigo")).thenReturn(true);
        when(encoder.encode(NUEVA)).thenReturn("hash-nuevo");
        RestablecerContrasenaRequest datos = new RestablecerContrasenaRequest(CORREO, CODIGO, NUEVA);

        assertTrue(servicio.restablecer(datos));
        assertFalse(servicio.restablecer(datos));

        assertEquals("hash-nuevo", usuario.getContrasena());
        assertNull(usuario.getCodigoRecuperacionHash());
        verify(encoder).matches(CODIGO, "hash-codigo");
        verify(repositorio).save(usuario);
    }

    private void prepararCodigoVigente() {
        usuario.setCodigoRecuperacionHash("hash-codigo");
        usuario.setCodigoRecuperacionVence(Instant.now().plusSeconds(300));
        usuario.setIntentosRecuperacion(0);
    }
}
