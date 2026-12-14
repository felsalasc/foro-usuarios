package cl.duoc.forousuarios.exception;

import org.springframework.http.HttpStatus;
public class RecoveryException extends RuntimeException {
    private final HttpStatus status;
    public RecoveryException(HttpStatus status,String message){super(message);this.status=status;}
    public HttpStatus status(){return status;}
    public static RecoveryException invalid(){return new RecoveryException(HttpStatus.BAD_REQUEST,"El enlace no es válido o venció. Solicita uno nuevo.");}
    public static RecoveryException unavailable(){return new RecoveryException(HttpStatus.SERVICE_UNAVAILABLE,"La recuperación no está disponible. Inténtalo más tarde.");}
}
