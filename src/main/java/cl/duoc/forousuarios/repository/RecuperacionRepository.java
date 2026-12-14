package cl.duoc.forousuarios.repository;

import cl.duoc.forousuarios.model.RecuperacionPassword;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface RecuperacionRepository extends JpaRepository<RecuperacionPassword,Long> {
    Optional<RecuperacionPassword> findByTokenHash(String hash);
    @Modifying(flushAutomatically=true)
    @Query("update RecuperacionPassword r set r.usada=true where r.usuarioId=:id")
    void invalidarUsuario(@Param("id") Long id);
}
