package cl.duocuc.usuarios.dto;

public record RestablecerContrasenaRequest(String correo, String codigo, String nueva) {
}
