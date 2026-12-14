package cl.duoc.forousuarios.dto;

import cl.duoc.forousuarios.validation.PasswordUtf8;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CambiarPasswordRequest(
        @NotBlank(message="La contraseña actual es obligatoria")
        @Size(max=256, message="La contraseña actual es demasiado larga") String passwordActual,
        @NotBlank(message="La nueva contraseña es obligatoria") @PasswordUtf8 String passwordNuevo) {
    @Override public String toString() { return "CambiarPasswordRequest[datos protegidos]"; }
}
