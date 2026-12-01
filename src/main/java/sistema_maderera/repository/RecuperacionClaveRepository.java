package sistema_maderera.repository;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import sistema_maderera.entity.RecuperacionClave;

public interface RecuperacionClaveRepository extends JpaRepository<RecuperacionClave, Long> {
    Optional<RecuperacionClave> findByHuellaToken(String huellaToken);

    @Query("select r.usuarioId from RecuperacionClave r where r.huellaToken = :huellaToken")
    Optional<Long> buscarUsuarioId(String huellaToken);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from RecuperacionClave r where r.usuarioId = :id")
    Optional<RecuperacionClave> bloquearPorUsuarioId(Long id);

    @Modifying
    @Query("delete from RecuperacionClave r where r.usuarioId in "
            + "(select u.id from Usuario u where u.empresa.id = :empresaId)")
    void invalidarPorEmpresa(Long empresaId);
}
