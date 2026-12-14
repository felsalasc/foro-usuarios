package cl.duoc.forousuarios;

import cl.duoc.forousuarios.support.JwtFixtures;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"local", "test"})
@Transactional
class CuentaPersonalApiTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @Autowired PasswordEncoder passwords;
    static final String BEFORE = "ClavePersonal123!", AFTER = "OtraPersonal456!";

    @Test
    void cambiaClaveRevocaTodasLasSesionesYPermiteNuevoLogin() throws Exception {
        registrar(BEFORE, 201);
        String first = login(BEFORE, 200), second = login(BEFORE, 200);
        cambiar(first, BEFORE, AFTER, 204);
        login(BEFORE, 401);
        String renewed = login(AFTER, 200);
        me(first, 401); me(second, 401); me(renewed, 200);
    }

    @Test
    void claveActualIncorrectaEs400PorCampoSinCerrarSesion() throws Exception {
        registrar(BEFORE, 201); String token = login(BEFORE, 200);
        var response = mvc.perform(put("/api/auth/password").header("Authorization", "Bearer " + token)
                .contentType(APPLICATION_JSON).content(body("Incorrecta123!", AFTER)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.passwordActual").isString())
                .andReturn().getResponse().getContentAsString();
        assertThat(response).doesNotContain("Incorrecta123!", AFTER, "PASSWORD_HASH");
        me(token, 200); login(BEFORE, 200); login(AFTER, 401);
    }

    @Test
    void rechazaLaMismaClave() throws Exception {
        registrar(BEFORE, 201); String token = login(BEFORE, 200);
        mvc.perform(put("/api/auth/password").header("Authorization", "Bearer " + token)
                .contentType(APPLICATION_JSON).content(body(BEFORE, BEFORE)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.passwordNuevo").isString());
        me(token, 200);
    }

    @Test
    void perfilNoPermiteCambiarPasswordSinClaveActual() throws Exception {
        long id = registrar(BEFORE, 201); String token = login(BEFORE, 200);
        mvc.perform(put("/api/usuarios/" + id).header("Authorization", "Bearer " + token)
                .contentType(APPLICATION_JSON).content(mapper.writeValueAsString(Map.of(
                        "nombre", "Persona", "correo", "personal@example.test", "password", AFTER))))
                .andExpect(status().isBadRequest());
        login(BEFORE, 200); login(AFTER, 401); me(token, 200);
    }

    @ParameterizedTest
    @ValueSource(strings={"abcdefgh1!", "ABCDEFGH1!", "Abcdefghi!", "Abcdefgh12", "Ab1!", "Clave 123!", "Abcdef1!\u2003"})
    void mismasReglasParaRegistroYCambio(String weak) throws Exception {
        registrar(weak, 400); registrar(BEFORE, 201);
        String token = login(BEFORE, 200);
        cambiar(token, BEFORE, weak, 400); me(token, 200);
    }

    @Test
    void conservaMaximo72BytesUtf8SinTruncar() throws Exception {
        String limit = "Aa1!" + "é".repeat(34);
        registrar(limit + "x", 400); registrar(limit, 201);
        String token = login(limit, 200);
        cambiar(token, limit + "x", AFTER, 400); me(token, 200);
        cambiar(token, limit, AFTER, 204);
    }

    @Test
    void loginHistoricoNoExigeNuevasReglas() throws Exception {
        long id = registrar(BEFORE, 201);
        jdbc.update("UPDATE USUARIOS SET PASSWORD_HASH=? WHERE ID=?", passwords.encode("Historica123"), id);
        em.clear(); String token = login("Historica123", 200);
        cambiar(token, "Historica123", AFTER, 204); login(AFTER, 200); me(token, 401);
    }

    @Test
    void jwtAnteriorSinMarcaNoAutoriza() throws Exception {
        long id = registrar(BEFORE, 201); Instant now = Instant.now();
        me(JwtFixtures.token(String.valueOf(id), now, now.plusSeconds(900), "foro-usuarios", List.of("foro-api")), 401);
    }

    @Test
    void exigeSesionYJsonEstricto() throws Exception {
        cambiar(null, BEFORE, AFTER, 401);
        registrar(BEFORE, 201); String token = login(BEFORE, 200);
        for (String invalid : List.of("{}", "null", "{", "{\"passwordActual\":123,\"passwordNuevo\":\"OtraPersonal456!\"}",
                "{\"passwordActual\":\"ClavePersonal123!\",\"passwordNuevo\":\"OtraPersonal456!\",\"id\":1}")) {
            mvc.perform(put("/api/auth/password").header("Authorization", "Bearer " + token)
                    .contentType(APPLICATION_JSON).content(invalid)).andExpect(status().isBadRequest());
        }
    }

    long registrar(String password, int expected) throws Exception {
        var response = mvc.perform(post("/api/auth/registro").contentType(APPLICATION_JSON)
                .content(mapper.writeValueAsString(Map.of("nombre", "Persona", "correo", "personal@example.test", "password", password))))
                .andExpect(status().is(expected)).andReturn().getResponse();
        return expected == 201 ? mapper.readTree(response.getContentAsString()).get("id").asLong() : 0;
    }
    String login(String password, int expected) throws Exception {
        var response = mvc.perform(post("/api/auth/login").contentType(APPLICATION_JSON)
                .content(mapper.writeValueAsString(Map.of("correo", "personal@example.test", "password", password))))
                .andExpect(status().is(expected)).andReturn().getResponse();
        return expected == 200 ? mapper.readTree(response.getContentAsString()).get("accessToken").asText() : "";
    }
    String body(String current, String next) throws Exception { return mapper.writeValueAsString(Map.of("passwordActual", current, "passwordNuevo", next)); }
    void cambiar(String token, String current, String next, int expected) throws Exception {
        var request = put("/api/auth/password").contentType(APPLICATION_JSON).content(body(current, next));
        if (token != null) request.header("Authorization", "Bearer " + token);
        mvc.perform(request).andExpect(status().is(expected));
    }
    void me(String token, int expected) throws Exception {
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token)).andExpect(status().is(expected));
    }
}
