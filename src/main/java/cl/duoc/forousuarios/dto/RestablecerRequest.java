package cl.duoc.forousuarios.dto;

import cl.duoc.forousuarios.validation.PasswordUtf8;
import jakarta.validation.constraints.*;

public record RestablecerRequest(
        @NotBlank(message="El enlace no es válido; solicita uno nuevo")
        @Pattern(regexp="[A-Za-z0-9_-]{43}",message="El enlace no es válido; solicita uno nuevo") String token,
        @NotBlank(message="La nueva contraseña es obligatoria") @PasswordUtf8 String passwordNuevo) {
    @Override public String toString(){return "RestablecerRequest[datos protegidos]";}
}
