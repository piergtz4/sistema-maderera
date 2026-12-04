package sistema_maderera.repository;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import sistema_maderera.entity.UsuarioTotp;

public interface UsuarioTotpRepository extends JpaRepository<UsuarioTotp, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from UsuarioTotp t where t.usuarioId = :usuarioId")
    Optional<UsuarioTotp> bloquearPorUsuarioId(Long usuarioId);
}
