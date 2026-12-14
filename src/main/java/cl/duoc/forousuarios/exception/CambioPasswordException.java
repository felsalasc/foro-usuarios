package cl.duoc.forousuarios.exception;

public class CambioPasswordException extends RuntimeException {
    private final String campo;
    public CambioPasswordException(String campo, String mensaje) { super(mensaje); this.campo=campo; }
    public String campo() { return campo; }
}
