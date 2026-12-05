package sistema_maderera.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "respaldos_mysql")
public class RespaldoMysql {
    @Id
    @Column(length = 120)
    private String archivo;

    @Column(name = "creado_en_utc", nullable = false)
    private LocalDateTime creadoEnUtc;

    protected RespaldoMysql() {}

    public String getArchivo() { return archivo; }
    public LocalDateTime getCreadoEnUtc() { return creadoEnUtc; }
}
