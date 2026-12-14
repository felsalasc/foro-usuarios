package cl.duoc.forousuarios;

import cl.duoc.forousuarios.recovery.*;
import cl.duoc.forousuarios.exception.RecoveryException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties="spring.datasource.url=jdbc:h2:mem:recovery_failure;MODE=Oracle;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc @ActiveProfiles({"local","test"})
class RecoveryFailureTest {
    @Autowired RecoveryService recovery;
    @MockitoBean RecoveryDelivery delivery;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate jdbc;
    @Test void falloDeEntregaRevierteElTokenSinCambiarLaCuenta() throws Exception {
        String email="failure-"+UUID.randomUUID()+"@example.test";
        var response=mvc.perform(post("/api/auth/registro").contentType(APPLICATION_JSON).content(mapper.writeValueAsString(Map.of(
                "nombre","Persona","correo",email,"password","AnteriorS8!123")))).andExpect(status().isCreated()).andReturn().getResponse();
        long id=mapper.readTree(response.getContentAsString()).get("id").asLong();
        doThrow(RecoveryException.unavailable()).when(delivery).deliver(anyString(),anyString());
        assertThatThrownBy(()->recovery.solicitar(email)).isInstanceOf(RecoveryException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM RECUPERACIONES_PASSWORD WHERE USUARIO_ID=?",Integer.class,id)).isZero();
        mvc.perform(post("/api/auth/login").contentType(APPLICATION_JSON).content(mapper.writeValueAsString(Map.of("correo",email,"password","AnteriorS8!123")))).andExpect(status().isOk());
    }
}
