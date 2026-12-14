package cl.duoc.forousuarios;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties="spring.datasource.url=jdbc:h2:mem:recovery_tests;MODE=Oracle;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
@ActiveProfiles({"local","test"})
@Import(RecoveryApiTest.Config.class)
class RecoveryApiTest {
    static final Path OUTBOX = tempDirectory();
    static final MutableClock CLOCK = new MutableClock();
    static final String BEFORE="AnteriorS8!123", AFTER="RecuperadaS8!456";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate jdbc;
    @Autowired ApplicationContext context;
    String email, ip;
    long id;
    @DynamicPropertySource static void properties(DynamicPropertyRegistry properties) {
        properties.add("app.recovery.outbox", OUTBOX::toString);
        properties.add("server.address", () -> "127.0.0.1");
        properties.add("app.recovery.frontend-url", () -> "http://127.0.0.1:4200");
    }
    @TestConfiguration static class Config {
        @Bean @Primary Clock recoveryTestClock() { return CLOCK; }
    }
    static class MutableClock extends Clock {
        volatile Instant now=Instant.parse("2026-12-13T15:00:00Z");
        public ZoneId getZone(){return ZoneOffset.UTC;}
        public Clock withZone(ZoneId zone){return this;}
        public Instant instant(){return now;}
        void advance(long seconds){now=now.plusSeconds(seconds);}
    }
    static Path tempDirectory(){try{return Files.createTempDirectory("foro-recovery-test-");}catch(Exception ex){throw new IllegalStateException(ex);}}
    @BeforeEach void setup() {
        email="recovery-"+UUID.randomUUID()+"@example.test";
        ip="test-"+UUID.randomUUID();
        CLOCK.now=Instant.parse("2026-12-13T15:00:00Z");
    }
    @AfterEach void drain() {
        if(context.containsBean("recoveryExecutor")) {
            var executor=context.getBean("recoveryExecutor",ThreadPoolTaskExecutor.class);
            await().atMost(Duration.ofSeconds(10)).until(() -> executor.getActiveCount()==0 && executor.getThreadPoolExecutor().getQueue().isEmpty());
        }
    }
    @Test void recuperaConEnlaceYRevocaClaveYJwt() throws Exception {
        register(); String old=login(BEFORE,200); request(); String token=deliveredToken();
        assertThat(jdbc.queryForObject("SELECT TOKEN_HASH FROM RECUPERACIONES_PASSWORD WHERE USUARIO_ID=?",String.class,id)).isEqualTo(hash(token));
        reset(token,AFTER,204); login(BEFORE,401); String renewed=login(AFTER,200);
        mvc.perform(get("/api/auth/me").header("Authorization","Bearer "+old)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/me").header("Authorization","Bearer "+renewed)).andExpect(status().isOk());
        reset(token,"TerceraS8!789",400);
    }
    @Test void cuentasAusentesEInactivasRecibenMismo202SinEntrega() throws Exception {
        String absent=mvc.perform(post("/api/auth/recuperacion").with(r->{r.setRemoteAddr(ip);return r;})
                .contentType(APPLICATION_JSON).content(json(Map.of("correo",email))))
                .andExpect(status().isAccepted()).andExpect(content().string(""))
                .andExpect(header().doesNotExist("Set-Cookie")).andReturn().getResponse().getContentAsString();
        drain(); assertThat(messages()).isEmpty();
        register(); String bearer=login(BEFORE,200);
        mvc.perform(delete("/api/usuarios/"+id).header("Authorization","Bearer "+bearer)).andExpect(status().isNoContent());
        request(); drain(); assertThat(messages()).isEmpty(); assertThat(absent).isEmpty();
    }
    @Test void tokenVencidoNoConsumeNiModificaClave() throws Exception {
        register(); request(); String token=deliveredToken(); CLOCK.advance(901);
        reset(token,AFTER,400); login(BEFORE,200);
    }
    @Test void cooldownConservaYReemplazoInvalidaElAnterior() throws Exception {
        register(); request(); String first=deliveredToken(); request(); drain();
        assertThat(messages()).hasSize(1); CLOCK.advance(61); request();
        await().atMost(Duration.ofSeconds(10)).until(() -> messages().size()==2); drain();
        String second=deliveredToken(); assertThat(second).isNotEqualTo(first);
        reset(first,AFTER,400); reset(second,AFTER,204);
    }
    @Test void cambioDeCorreoDeIdaYVueltaNoReviveEnlace() throws Exception {
        register(); String bearer=login(BEFORE,200); request(); String token=deliveredToken();
        for(String address:List.of("nuevo-"+email,email)) {
            mvc.perform(put("/api/usuarios/"+id).header("Authorization","Bearer "+bearer).contentType(APPLICATION_JSON)
                    .content(json(Map.of("nombre","Persona","correo",address)))).andExpect(status().isOk());
        }
        reset(token,AFTER,400); login(BEFORE,200);
    }
    @Test void cambioDeClaveInvalidaEnlaceYBajaNoSeRecupera() throws Exception {
        register(); String bearer=login(BEFORE,200); request(); String token=deliveredToken();
        mvc.perform(put("/api/auth/password").header("Authorization","Bearer "+bearer).contentType(APPLICATION_JSON)
                .content(json(Map.of("passwordActual",BEFORE,"passwordNuevo",AFTER)))).andExpect(status().isNoContent());
        reset(token,"TerceraS8!789",400); CLOCK.advance(61); request(); token=deliveredToken();
        bearer=login(AFTER,200);
        mvc.perform(delete("/api/usuarios/"+id).header("Authorization","Bearer "+bearer)).andExpect(status().isNoContent());
        reset(token,"TerceraS8!789",400); login(AFTER,401);
    }
    @Test void reglasYClaveIgualNoConsumenToken() throws Exception {
        register(); request(); String token=deliveredToken();
        for(String weak:List.of("debil","abcdefgh1!","Abcdefgh12","Aa1!"+"é".repeat(35),BEFORE)) reset(token,weak,400);
        reset(token,AFTER,204);
    }
    @Test void tokenAlteradoYJsonAjenoSon400SinSecretos() throws Exception {
        register(); request(); String token=deliveredToken();
        String altered=(token.charAt(0)=='A'?"B":"A")+token.substring(1);
        var response=mvc.perform(post("/api/auth/restablecer").contentType(APPLICATION_JSON).content(json(Map.of("token",altered,"passwordNuevo",AFTER))))
                .andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();
        assertThat(response).doesNotContain(altered,AFTER,email,"PASSWORD_HASH");
        for(String body:List.of("{}","null","{",json(Map.of("token",token,"passwordNuevo",AFTER,"id",id)))) {
            mvc.perform(post("/api/auth/restablecer").contentType(APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        }
        reset(token,AFTER,204);
    }
    @Test void endpointsPublicosIgnoranBearerObsoletoYGetNoConsume() throws Exception {
        register(); request(); String token=deliveredToken();
        mvc.perform(get("/api/auth/restablecer").param("token",token)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/restablecer").header("Authorization","Bearer obsoleto").contentType(APPLICATION_JSON)
                .content(json(Map.of("token",token,"passwordNuevo",AFTER)))).andExpect(status().isNoContent());
    }
    @Test void limitaPorIpSinDependerDeCuentaNiConfiarEnCabecera() throws Exception {
        for(int i=0;i<10;i++) request();
        mvc.perform(post("/api/auth/recuperacion").with(r->{r.setRemoteAddr(ip);return r;}).header("X-Forwarded-For","otro")
                .contentType(APPLICATION_JSON).content(json(Map.of("correo",email))))
                .andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After","60"));
    }
    @Test void dosConsumosConcurrentesSoloPermitenUno() throws Exception {
        register(); request(); String token=deliveredToken();
        var executor=Executors.newFixedThreadPool(2);
        try {
            Callable<Integer> action=()->mvc.perform(post("/api/auth/restablecer").contentType(APPLICATION_JSON)
                    .content(json(Map.of("token",token,"passwordNuevo",AFTER)))).andReturn().getResponse().getStatus();
            var results=executor.invokeAll(List.of(action,action));
            assertThat(List.of(results.get(0).get(),results.get(1).get())).containsExactlyInAnyOrder(204,400);
        } finally {executor.shutdownNow();}
    }
    @Test void correoOJsonInvalidoNoSeEncola() throws Exception {
        for(String body:List.of("{}","null","{",json(Map.of("correo","mal")),json(Map.of("correo",email,"rol","ADMINISTRADOR"))))
            mvc.perform(post("/api/auth/recuperacion").contentType(APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
    }
    void register() throws Exception {
        var response=mvc.perform(post("/api/auth/registro").contentType(APPLICATION_JSON)
                .content(json(Map.of("nombre","Persona","correo",email,"password",BEFORE)))).andExpect(status().isCreated()).andReturn().getResponse();
        id=mapper.readTree(response.getContentAsString()).get("id").asLong();
    }
    String login(String password,int expected) throws Exception {
        var response=mvc.perform(post("/api/auth/login").contentType(APPLICATION_JSON).content(json(Map.of("correo",email,"password",password))))
                .andExpect(status().is(expected)).andReturn().getResponse();
        return expected==200?mapper.readTree(response.getContentAsString()).get("accessToken").asText():"";
    }
    void request() throws Exception {
        mvc.perform(post("/api/auth/recuperacion").with(r->{r.setRemoteAddr(ip);return r;}).header("Authorization","Bearer obsoleto")
                .contentType(APPLICATION_JSON).content(json(Map.of("correo",email.toUpperCase(Locale.ROOT)))))
                .andExpect(status().isAccepted()).andExpect(content().string(""));
    }
    void reset(String token,String password,int expected) throws Exception {
        mvc.perform(post("/api/auth/restablecer").contentType(APPLICATION_JSON).content(json(Map.of("token",token,"passwordNuevo",password))))
                .andExpect(status().is(expected));
    }
    String json(Object value) throws Exception {return mapper.writeValueAsString(value);}
    List<String> messages() throws Exception {
        try(var paths=Files.list(OUTBOX)) {var result=new ArrayList<String>();for(Path path:paths.toList()){String value=Files.readString(path);if(value.contains("To: "+email+"\r\n"))result.add(value);}return result;}
    }
    String deliveredToken() {
        final String[] found={null};
        await().atMost(Duration.ofSeconds(10)).until(()->{
            for(String message:messages()) {var match=Pattern.compile("#token=([A-Za-z0-9_-]{43})").matcher(message);
                if(match.find() && jdbc.queryForObject("SELECT COUNT(*) FROM RECUPERACIONES_PASSWORD WHERE USUARIO_ID=? AND TOKEN_HASH=?",Integer.class,id,hash(match.group(1)))==1){found[0]=match.group(1);return true;}}
            return false;
        }); drain(); return found[0];
    }
    static String hash(String token) throws Exception {return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII)));}
}
