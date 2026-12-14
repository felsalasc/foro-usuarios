package cl.duoc.forousuarios.dto;

import jakarta.validation.constraints.Null;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.Locale;

public record ActualizarUsuarioRequest(
        @NotBlank(message = "El nombre es obligatorio")
        @Size(max = 100, message = "El nombre admite hasta 100 caracteres") String nombre,
        @NotBlank(message = "El correo es obligatorio")
        @Email(message = "El correo debe tener un formato válido")
        @Size(max = 254, message = "El correo admite hasta 254 caracteres") String correo,
        @Null(message = "Usa la operación de cambio de contraseña con tu clave actual") String password) {
    public ActualizarUsuarioRequest {
        nombre = nombre == null ? null : nombre.strip();
        correo = correo == null ? null : correo.strip().toLowerCase(Locale.ROOT);
    }

    @Override
    public String toString() { return "ActualizarUsuarioRequest[datos protegidos]"; }
}
