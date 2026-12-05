package sistema_maderera.repository;

import org.springframework.data.repository.Repository;
import sistema_maderera.entity.RespaldoMysql;

import java.util.Optional;

public interface RespaldoMysqlRepository extends Repository<RespaldoMysql, String> {
    Optional<RespaldoMysql> findFirstByOrderByCreadoEnUtcDescArchivoDesc();
}
