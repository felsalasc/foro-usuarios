package cl.duoc.forousuarios.recovery;
public interface RecoveryDelivery {
    void ensureReady();
    void deliver(String correo,String token);
}
