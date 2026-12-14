package cl.duoc.forousuarios.recovery;

import cl.duoc.forousuarios.model.*;
import cl.duoc.forousuarios.repository.*;
import cl.duoc.forousuarios.security.JwtService;
import cl.duoc.forousuarios.exception.*;
import jakarta.persistence.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;

@Service
public class RecoveryService {
    private final UsuarioRepository users;
    private final RecuperacionRepository recoveries;
    private final JwtService jwt;
    private final PasswordEncoder passwords;
    private final RecoveryDelivery delivery;
    private final Clock clock;
    private final EntityManager em;
    private final SecureRandom random=new SecureRandom();
    public RecoveryService(UsuarioRepository users,RecuperacionRepository recoveries,JwtService jwt,
            PasswordEncoder passwords,RecoveryDelivery delivery,Clock clock,EntityManager em){
        this.users=users;this.recoveries=recoveries;this.jwt=jwt;this.passwords=passwords;
        this.delivery=delivery;this.clock=clock;this.em=em;
    }
    @Transactional public void solicitar(String correo){
        var found=users.findByCorreo(correo);
        if(found.isEmpty())return;
        Usuario user=lockUser(found.get().getId());
        if(!Boolean.TRUE.equals(user.getActivo()) || !correo.equals(user.getCorreo()))return;
        var existing=recoveries.findById(user.getId());
        existing.ifPresent(r->em.refresh(r,LockModeType.PESSIMISTIC_WRITE));
        var now=OffsetDateTime.ofInstant(clock.instant(),ZoneOffset.UTC);
        if(existing.isPresent() && existing.get().getSolicitadaEn().plusSeconds(60).isAfter(now))return;
        byte[] bytes=new byte[32];random.nextBytes(bytes);
        String token=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        var recovery=existing.orElseGet(()->new RecuperacionPassword(user));
        recovery.renovar(hash(token),jwt.marcaCredencial(user.getPasswordHash()),correo,now);
        if(existing.isEmpty())em.persist(recovery);
        em.flush();
        delivery.deliver(correo,token);
    }
    @Transactional public void restablecer(String token,String password){
        var found=recoveries.findByTokenHash(hash(token)).orElseThrow(RecoveryException::invalid);
        Usuario user=lockUser(found.getUsuarioId());
        em.refresh(found,LockModeType.PESSIMISTIC_WRITE);
        if(found.isUsada() || !MessageDigest.isEqual(found.getTokenHash().getBytes(StandardCharsets.US_ASCII),hash(token).getBytes(StandardCharsets.US_ASCII))
                || !found.getExpiraEn().toInstant().isAfter(clock.instant()) || !Boolean.TRUE.equals(user.getActivo())
                || !found.getCorreo().equals(user.getCorreo()) || !jwt.coincideCredencial(found.getCredencialMarca(),user.getPasswordHash()))
            throw RecoveryException.invalid();
        if(passwords.matches(password,user.getPasswordHash()))
            throw new CambioPasswordException("passwordNuevo","Elige una contraseña distinta de la actual");
        user.actualizar(user.getNombre(),user.getCorreo(),passwords.encode(password));
        found.consumir();users.saveAndFlush(user);recoveries.saveAndFlush(found);
    }
    private Usuario lockUser(Long id){
        var user=users.bloquearPorId(id).orElseThrow(RecoveryException::invalid);
        em.refresh(user,LockModeType.PESSIMISTIC_WRITE);return user;
    }
    static String hash(String token){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII)));}
        catch(NoSuchAlgorithmException ex){throw new IllegalStateException("SHA256 no disponible",ex);}
    }
}
