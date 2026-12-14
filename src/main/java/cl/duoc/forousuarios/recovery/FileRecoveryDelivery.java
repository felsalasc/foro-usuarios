package cl.duoc.forousuarios.recovery;

import cl.duoc.forousuarios.exception.RecoveryException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.net.URI;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.io.IOException;
import java.util.*;

@Component
public class FileRecoveryDelivery implements RecoveryDelivery {
    private final Path directory;
    private final String frontend;
    public FileRecoveryDelivery(@Value("${app.recovery.outbox:}") String outbox,
            @Value("${app.recovery.frontend-url:http://127.0.0.1:4200}") String frontend,
            @Value("${server.address:}") String address) {
        this.frontend=frontend;
        if(outbox.isBlank()){directory=null;return;}
        URI uri=URI.create(frontend);
        if(!Set.of("127.0.0.1","::1").contains(address) || !"http".equals(uri.getScheme())
                || !Set.of("127.0.0.1","[::1]","::1").contains(uri.getHost()) || uri.getRawUserInfo()!=null
                || uri.getRawQuery()!=null || uri.getRawFragment()!=null || !uri.getPath().isEmpty())
            throw new IllegalArgumentException("El buzón de recuperación solo se permite en loopback con origen fijo");
        directory=Path.of(outbox).toAbsolutePath().normalize();
        try {
            if(Files.isSymbolicLink(directory))throw new IOException("Buzón no válido");
            Files.createDirectories(directory);privatePermissions(directory,true);
        }catch(IOException ex){throw new IllegalStateException("No se pudo preparar el buzón privado",ex);}
    }
    @Override public void ensureReady(){
        if(directory==null || !Files.isDirectory(directory,LinkOption.NOFOLLOW_LINKS) || !Files.isWritable(directory))
            throw RecoveryException.unavailable();
    }
    @Override public void deliver(String correo,String token){
        ensureReady();
        if(!correo.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+") || !token.matches("[A-Za-z0-9_-]{43}"))
            throw RecoveryException.unavailable();
        Path file=directory.resolve(UUID.randomUUID()+".eml");
        String message="To: "+correo+"\r\nSubject: Recuperacion de Foro Nexo\r\nMIME-Version: 1.0\r\nContent-Type: text/plain; charset=UTF-8\r\n\r\n"
                +"Para restablecer tu contrasena abre este enlace. Vence en 15 minutos y se usa una sola vez.\r\n"
                +frontend+"/restablecer#token="+token+"\r\nSi no lo solicitaste, ignora este mensaje.\r\n";
        try{Files.writeString(file,message,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);privatePermissions(file,false);}
        catch(IOException ex){throw RecoveryException.unavailable();}
    }
    private static void privatePermissions(Path path,boolean directory) throws IOException {
        var acl=Files.getFileAttributeView(path,AclFileAttributeView.class,LinkOption.NOFOLLOW_LINKS);
        if(acl!=null){
            var entry=AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(Files.getOwner(path))
                    .setPermissions(EnumSet.allOf(AclEntryPermission.class));
            if(directory)entry.setFlags(AclEntryFlag.FILE_INHERIT,AclEntryFlag.DIRECTORY_INHERIT);
            acl.setAcl(List.of(entry.build()));
        }else if(Files.getFileAttributeView(path,PosixFileAttributeView.class)!=null){
            Files.setPosixFilePermissions(path,PosixFilePermissions.fromString(directory?"rwx------":"rw-------"));
        }else throw new IOException("No se pueden garantizar permisos privados del buzón");
    }
}
