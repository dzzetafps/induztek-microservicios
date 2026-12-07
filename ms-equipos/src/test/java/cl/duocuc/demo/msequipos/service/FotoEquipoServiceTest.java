package cl.duocuc.demo.msequipos.service;

import cl.duocuc.demo.msequipos.entity.Equipo;
import cl.duocuc.demo.msequipos.repository.EquipoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class FotoEquipoServiceTest {

    @TempDir
    Path directorio;

    private EquipoRepository repository;
    private PlatformTransactionManager transactionManager;
    private FotoEquipoService service;
    private Equipo equipo;

    @BeforeEach
    void preparar() {
        repository = mock(EquipoRepository.class);
        transactionManager = mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any(TransactionDefinition.class)))
                .thenReturn(new SimpleTransactionStatus());
        service = new FotoEquipoService(
                repository, transactionManager, directorio.toString());
        equipo = new Equipo();
        equipo.setId(1L);
        when(repository.buscarParaActualizarFoto(1L)).thenReturn(Optional.of(equipo));
    }

    @Test
    void guardarCamaraConservaGaleriaYPermiteLeerArchivoTrasReiniciar() throws Exception {
        equipo.setFotoGaleriaUrl("/foto-galeria-existente.png");
        MockMultipartFile archivo = fotoValida();

        Equipo resultado = service.guardarFoto(1L, "camara", archivo);

        assertTrue(resultado.getFotoCamaraUrl().startsWith("/api/equipos/fotos/"));
        assertEquals("/foto-galeria-existente.png", resultado.getFotoGaleriaUrl());
        assertArrayEquals(archivo.getBytes(), Files.readAllBytes(ruta(resultado.getFotoCamaraUrl())));
        verify(transactionManager).commit(any());

        FotoEquipoService nuevoService = new FotoEquipoService(
                repository, transactionManager, directorio.toString());
        assertTrue(nuevoService.obtenerFoto(ruta(resultado.getFotoCamaraUrl())
                .getFileName().toString()).exists());
    }

    @Test
    void reemplazarGaleriaEliminaSoloFotoAnterior() throws Exception {
        service.guardarFoto(1L, "camara", fotoValida());
        Path camara = ruta(equipo.getFotoCamaraUrl());
        service.guardarFoto(1L, "galeria", fotoValida());
        Path anterior = ruta(equipo.getFotoGaleriaUrl());

        service.guardarFoto(1L, "galeria", fotoValida());

        assertFalse(Files.exists(anterior));
        assertTrue(Files.exists(camara));
        assertTrue(Files.exists(ruta(equipo.getFotoGaleriaUrl())));
        assertEquals(2, cantidadArchivos());
    }

    @Test
    void rechazarArchivoFalsoAunqueTengaExtensionJpg() {
        MockMultipartFile falso = new MockMultipartFile(
                "archivo", "foto.jpg", "image/jpeg", new byte[]{1, 2, 3});

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.guardarFoto(1L, "camara", falso));

        assertEquals(400, error.getStatusCode().value());
        verifyNoInteractions(repository);
    }

    @Test
    void rechazarFotoVaciaYFotoMayorA5Mb() {
        MockMultipartFile vacio = new MockMultipartFile("archivo", new byte[0]);
        MockMultipartFile grande = new MockMultipartFile(
                "archivo", new byte[5 * 1024 * 1024 + 1]);

        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> service.guardarFoto(1L, "camara", vacio)).getStatusCode().value());
        assertEquals(413, assertThrows(ResponseStatusException.class,
                () -> service.guardarFoto(1L, "camara", grande)).getStatusCode().value());
        verifyNoInteractions(repository);
    }

    @Test
    void equipoInexistenteNoDejaArchivoGuardado() throws Exception {
        when(repository.buscarParaActualizarFoto(1L)).thenReturn(Optional.empty());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.guardarFoto(1L, "camara", fotoValida()));

        assertEquals(404, error.getStatusCode().value());
        assertEquals(0, cantidadArchivos());
        verify(transactionManager).rollback(any());
    }

    @Test
    void errorAlGuardarEnBdConservaArchivoAnterior() throws Exception {
        service.guardarFoto(1L, "camara", fotoValida());
        Path anterior = ruta(equipo.getFotoCamaraUrl());
        doThrow(new IllegalStateException("Fallo de BD"))
                .when(repository).saveAndFlush(any(Equipo.class));

        assertThrows(IllegalStateException.class,
                () -> service.guardarFoto(1L, "camara", fotoValida()));

        assertTrue(Files.exists(anterior));
        assertEquals(1, cantidadArchivos());
        verify(transactionManager).rollback(any());
    }

    @Test
    void errorAlConfirmarTransaccionConservaArchivoAnterior() throws Exception {
        service.guardarFoto(1L, "camara", fotoValida());
        Path anterior = ruta(equipo.getFotoCamaraUrl());
        doThrow(new TransactionSystemException("Fallo al confirmar"))
                .when(transactionManager).commit(any());

        assertThrows(TransactionSystemException.class,
                () -> service.guardarFoto(1L, "camara", fotoValida()));

        assertTrue(Files.exists(anterior));
        assertEquals(1, cantidadArchivos());
    }

    @Test
    void rechazarRutaAjenaYOrigenInvalido() throws Exception {
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> service.obtenerFoto("../application.properties")).getStatusCode().value());
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> service.guardarFoto(1L, "otro", fotoValida())).getStatusCode().value());
        assertEquals(0, cantidadArchivos());
    }

    private MockMultipartFile fotoValida() throws Exception {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", salida);
        return new MockMultipartFile("archivo", "foto.png", "image/png", salida.toByteArray());
    }

    private Path ruta(String url) {
        return directorio.resolve(url.substring(url.lastIndexOf('/') + 1));
    }

    private long cantidadArchivos() throws Exception {
        try (var archivos = Files.list(directorio)) {
            return archivos.count();
        }
    }
}
