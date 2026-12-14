package cl.duoc.forousuarios.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;

import javax.crypto.spec.SecretKeySpec;
import javax.crypto.Mac;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;

@Service
public class JwtService {
    private final Clock clock;
    private final JwtEncoder encoder;
    private final NimbusJwtDecoder decoder;
    private final SecretKeySpec credentialKey;
    public record IdentidadToken(Long id, String credencial) {}

    public JwtService(@Value("${security.jwt.secret-base64}") String secretBase64, Clock clock) {
        this.clock = clock;
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(secretBase64);
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new IllegalArgumentException("JWT_SECRET_BASE64 debe ser Base64 válido");
        }
        if (bytes.length < 32) throw new IllegalArgumentException("JWT_SECRET_BASE64 requiere al menos 32 bytes");
        var key = new SecretKeySpec(bytes, "HmacSHA256");
        credentialKey = key;
        encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        var timestamp = new JwtTimestampValidator(Duration.ofSeconds(30));
        timestamp.setClock(clock);
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(timestamp,
                new JwtIssuerValidator("foro-usuarios"), this::validarClaims));
    }

    public String emitir(Long id, String passwordHash) {
        if (id == null || id <= 0) throw new IllegalArgumentException("El identificador debe ser positivo");
        Instant now = clock.instant();
        var claims = JwtClaimsSet.builder().issuer("foro-usuarios").audience(List.of("foro-api"))
                .subject(id.toString()).claim("cred", marcaCredencial(passwordHash))
                .issuedAt(now).expiresAt(now.plusSeconds(900)).build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    public IdentidadToken validar(String token) {
        Jwt jwt = decoder.decode(token);
        try {
            long id = Long.parseLong(jwt.getSubject());
            if (id <= 0) throw new NumberFormatException();
            Object credential = jwt.getClaims().get("cred");
            if (!(credential instanceof String stamp) || !stamp.matches("[A-Za-z0-9_-]{43}"))
                throw new BadJwtException("Marca de credencial inválida");
            return new IdentidadToken(id, stamp);
        } catch (NumberFormatException ex) {
            throw new BadJwtException("Sujeto inválido");
        }
    }

    public boolean coincideCredencial(String stamp, String passwordHash) {
        return stamp != null && MessageDigest.isEqual(stamp.getBytes(StandardCharsets.US_ASCII),
                marcaCredencial(passwordHash).getBytes(StandardCharsets.US_ASCII));
    }

    public String marcaCredencial(String passwordHash) {
        if (passwordHash == null || passwordHash.isBlank()) throw new IllegalArgumentException("Hash requerido");
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(credentialKey);
            return Base64.getUrlEncoder().withoutPadding().encodeToString(
                    mac.doFinal(("foro-usuarios:credential:v1\u0000" + passwordHash).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException ex) { throw new IllegalStateException("No se pudo verificar la credencial", ex); }
    }

    private OAuth2TokenValidatorResult validarClaims(Jwt jwt) {
        Instant issuedAt = jwt.getIssuedAt();
        Instant expiresAt = jwt.getExpiresAt();
        if (issuedAt == null || expiresAt == null || !expiresAt.isAfter(issuedAt)
                || issuedAt.isAfter(clock.instant().plusSeconds(30))
                || jwt.getAudience() == null || !jwt.getAudience().contains("foro-api")) {
            return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Claims inválidos", null));
        }
        return OAuth2TokenValidatorResult.success();
    }
}
