package cl.duocuc.demo.msequipos.controller;

import cl.duocuc.demo.msequipos.entity.Equipo;
import cl.duocuc.demo.msequipos.service.FotoEquipoService;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
@RequestMapping("/api/equipos")
public class FotoEquipoController {

    private final FotoEquipoService fotoEquipoService;

    public FotoEquipoController(FotoEquipoService fotoEquipoService) {
        this.fotoEquipoService = fotoEquipoService;
    }

    @PostMapping(
            value = "/{id}/fotos/{origen}",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Equipo subirFoto(
            @PathVariable("id") Long id,
            @PathVariable("origen") String origen,
            @RequestPart("archivo") MultipartFile archivo) {

        return fotoEquipoService.guardarFoto(id, origen, archivo);
    }

    @GetMapping("/fotos/{nombre}")
    public ResponseEntity<Resource> verFoto(
            @PathVariable("nombre") String nombre) {

        Resource foto = fotoEquipoService.obtenerFoto(nombre);

        MediaType tipo = nombre.endsWith(".png")
                ? MediaType.IMAGE_PNG
                : MediaType.IMAGE_JPEG;

        return ResponseEntity.ok()
                .contentType(tipo)
                .header("X-Content-Type-Options", "nosniff")
                .body(foto);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> manejarError(
            ResponseStatusException e) {

        String mensaje = e.getReason() == null
                ? "Error al procesar la foto"
                : e.getReason();

        return ResponseEntity.status(e.getStatusCode())
                .body(Map.of("message", mensaje));
    }
}