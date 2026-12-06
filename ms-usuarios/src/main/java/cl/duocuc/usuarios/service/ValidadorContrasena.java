package cl.duocuc.usuarios.service;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.regex.Pattern;

final class ValidadorContrasena {

    private static final Pattern MAYUSCULA = Pattern.compile("\\p{Lu}");
    private static final Pattern MINUSCULA = Pattern.compile("\\p{Ll}");
    private static final Pattern NUMERO = Pattern.compile("\\p{Nd}");
    private static final Pattern ESPECIAL = Pattern.compile("[\\p{P}\\p{S}]");

    private ValidadorContrasena() {
    }

    static void validar(String contrasena) {
        if (contrasena == null || contrasena.codePointCount(0, contrasena.length()) < 8) {
            throw error("al menos 8 caracteres");
        }
        if (!MAYUSCULA.matcher(contrasena).find()) {
            throw error("al menos una letra mayúscula");
        }
        if (!MINUSCULA.matcher(contrasena).find()) {
            throw error("al menos una letra minúscula");
        }
        if (!NUMERO.matcher(contrasena).find()) {
            throw error("al menos un número");
        }
        if (!ESPECIAL.matcher(contrasena).find()) {
            throw error("al menos un carácter especial");
        }
    }

    private static ResponseStatusException error(String requisito) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "La contraseña debe tener " + requisito);
    }
}
