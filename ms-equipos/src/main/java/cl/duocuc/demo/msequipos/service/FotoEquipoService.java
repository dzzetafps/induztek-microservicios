package cl.duocuc.demo.msequipos.service;

import cl.duocuc.demo.msequipos.entity.Equipo;
import cl.duocuc.demo.msequipos.repository.EquipoRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Iterator;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

@Service
public class FotoEquipoService {

    private static final Logger log =
            LoggerFactory.getLogger(FotoEquipoService.class);

    private static final String PREFIJO_URL = "/api/equipos/fotos/";
    private static final int MAX_BYTES = 5 * 1024 * 1024;
    private static final long MAX_PIXELES = 12_000_000;

    private static final String NOMBRE_VALIDO =
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|png)";

    private final EquipoRepository equipoRepository;
    private final TransactionTemplate transaccion;
    private final Path directorio;

    public FotoEquipoService(
            EquipoRepository equipoRepository,
            PlatformTransactionManager transactionManager,
            @Value("${app.fotos.directorio}") String directorio) {

        this.equipoRepository = equipoRepository;
        this.transaccion = new TransactionTemplate(transactionManager);

        this.transaccion.setPropagationBehavior(
                TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        this.directorio = Path.of(directorio).toAbsolutePath().normalize();
    }

    public Equipo guardarFoto(
            Long equipoId,
            String origen,
            MultipartFile archivo) {

        if (equipoId == null || equipoId <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "ID de equipo inválido");
        }

        if (!"camara".equals(origen) && !"galeria".equals(origen)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "El origen debe ser camara o galeria");
        }

        byte[] contenido = leerArchivo(archivo);
        String extension = validarImagen(contenido);
        String nombre = UUID.randomUUID() + "." + extension;

        Path destino = directorio.resolve(nombre);
        String nuevaUrl = PREFIJO_URL + nombre;

        CambioFoto cambio;

        try {
            Files.createDirectories(directorio);
            Files.write(destino, contenido, StandardOpenOption.CREATE_NEW);

            cambio = Objects.requireNonNull(transaccion.execute(estado -> {
                Equipo equipo = equipoRepository
                        .buscarParaActualizarFoto(equipoId)
                        .orElseThrow(() -> new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Equipo no encontrado"));

                String anterior;

                if ("camara".equals(origen)) {
                    anterior = equipo.getFotoCamaraUrl();
                    equipo.setFotoCamaraUrl(nuevaUrl);
                } else {
                    anterior = equipo.getFotoGaleriaUrl();
                    equipo.setFotoGaleriaUrl(nuevaUrl);
                }

                equipoRepository.saveAndFlush(equipo);

                return new CambioFoto(equipo, anterior);
            }));

        } catch (IOException e) {
            eliminarArchivo(destino);

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "No se pudo guardar la foto",
                    e);

        } catch (RuntimeException e) {
            eliminarArchivo(destino);
            throw e;
        }

        eliminarFotoAnterior(cambio.urlAnterior());

        return cambio.equipo();
    }

    public Resource obtenerFoto(String nombre) {
        if (nombre == null || !nombre.matches(NOMBRE_VALIDO)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Foto no encontrada");
        }

        Path ruta = directorio.resolve(nombre);

        if (!Files.isRegularFile(ruta) || !Files.isReadable(ruta)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Foto no encontrada");
        }

        return new FileSystemResource(ruta);
    }

    private byte[] leerArchivo(MultipartFile archivo) {
        if (archivo == null || archivo.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Seleccione una foto");
        }

        if (archivo.getSize() > MAX_BYTES) {
            throw new ResponseStatusException(
                    HttpStatus.CONTENT_TOO_LARGE,
                    "La foto no puede superar 5 MB");
        }

        try (var entrada = archivo.getInputStream()) {
            byte[] contenido = entrada.readNBytes(MAX_BYTES + 1);

            if (contenido.length > MAX_BYTES) {
                throw new ResponseStatusException(
                        HttpStatus.CONTENT_TOO_LARGE,
                        "La foto no puede superar 5 MB");
            }

            return contenido;

        } catch (IOException e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "No se pudo leer la foto",
                    e);
        }
    }

    private String validarImagen(byte[] contenido) {
        try (var entrada = new MemoryCacheImageInputStream(
                new ByteArrayInputStream(contenido))) {

            Iterator<ImageReader> lectores = ImageIO.getImageReaders(entrada);

            if (!lectores.hasNext()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "El archivo debe ser una imagen JPG o PNG");
            }

            ImageReader lector = lectores.next();

            try {
                lector.setInput(entrada, true, true);

                String formato = lector.getFormatName()
                        .toLowerCase(Locale.ROOT);

                if (!formato.equals("jpeg") && !formato.equals("png")) {
                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Solo se permiten imágenes JPG o PNG");
                }

                int ancho = lector.getWidth(0);
                int alto = lector.getHeight(0);

                if (ancho <= 0
                        || alto <= 0
                        || (long) ancho * alto > MAX_PIXELES) {

                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "La foto no puede superar 12 megapíxeles");
                }

                lector.read(0).flush();

                return formato.equals("jpeg") ? "jpg" : "png";

            } finally {
                lector.dispose();
            }

        } catch (IOException e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "La imagen está dañada o no se puede leer",
                    e);
        }
    }

    private void eliminarFotoAnterior(String url) {
        if (url != null && url.startsWith(PREFIJO_URL)) {
            String nombre = url.substring(PREFIJO_URL.length());

            if (nombre.matches(NOMBRE_VALIDO)) {
                eliminarArchivo(directorio.resolve(nombre));
            }
        }
    }

    private void eliminarArchivo(Path ruta) {
        try {
            Files.deleteIfExists(ruta);
        } catch (IOException e) {
            log.warn(
                    "No se pudo eliminar el archivo de foto {}",
                    ruta.getFileName(),
                    e);
        }
    }

    private record CambioFoto(Equipo equipo, String urlAnterior) {
    }
}