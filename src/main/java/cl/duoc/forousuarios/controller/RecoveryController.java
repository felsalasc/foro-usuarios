package cl.duoc.forousuarios.controller;

import cl.duoc.forousuarios.dto.*;
import cl.duoc.forousuarios.recovery.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class RecoveryController {
    private final RecoveryRequests requests;
    private final RecoveryService recovery;
    public RecoveryController(RecoveryRequests requests,RecoveryService recovery){this.requests=requests;this.recovery=recovery;}
    @PostMapping("/recuperacion") public ResponseEntity<Void> solicitar(@Valid @RequestBody RecuperacionRequest data,HttpServletRequest request){
        requests.accept(data.correo(),request.getRemoteAddr());return ResponseEntity.accepted().build();
    }
    @PostMapping("/restablecer") public ResponseEntity<Void> restablecer(@Valid @RequestBody RestablecerRequest data){
        recovery.restablecer(data.token(),data.passwordNuevo());return ResponseEntity.noContent().build();
    }
}
