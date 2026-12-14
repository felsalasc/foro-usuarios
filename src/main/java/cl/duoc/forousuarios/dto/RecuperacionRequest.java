package cl.duoc.forousuarios.dto;

import jakarta.validation.constraints.*;
import java.util.Locale;

public record RecuperacionRequest(
        @NotBlank(message="El correo es obligatorio") @Email(message="Ingresa un correo válido")
        @Size(max=254,message="El correo admite hasta 254 caracteres")
        @Pattern(regexp="^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$",message="Ingresa un correo válido") String correo) {
    public RecuperacionRequest {correo=correo==null?null:correo.strip().toLowerCase(Locale.ROOT);}
    @Override public String toString(){return "RecuperacionRequest[datos protegidos]";}
}
