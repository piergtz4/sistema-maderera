package sistema_maderera.service;

import com.sun.management.OperatingSystemMXBean;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import sistema_maderera.repository.RespaldoMysqlRepository;

import javax.sql.DataSource;
import java.lang.management.ManagementFactory;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Service
public class MonitoreoPlataformaService {
    private static final double BYTES_POR_MIB = 1024.0 * 1024;
    private static final ResumenRespaldo RESPALDO_NO_DISPONIBLE = new ResumenRespaldo(false, null, null);
    private static final ResumenRespaldo SIN_RESPALDOS = new ResumenRespaldo(true, null, null);

    private final DataSource datos;
    private final RespaldoMysqlRepository respaldos;
    private final Clock reloj;

    public MonitoreoPlataformaService(DataSource datos, RespaldoMysqlRepository respaldos, Clock reloj) {
        this.datos = datos;
        this.respaldos = respaldos;
        this.reloj = reloj;
    }

    // Toma una lectura del proceso y comprueba la conexión a la base de datos
    public Lectura consultar() {
        boolean baseDisponible = comprobarBaseDeDatos();
        Double cpuPorcentaje = null;
        Memoria memoria = null;
        if (ManagementFactory.getOperatingSystemMXBean() instanceof OperatingSystemMXBean sistema) {
            double carga = sistema.getProcessCpuLoad();
            if (carga >= 0 && carga <= 1) {
                cpuPorcentaje = carga * 100;
            }

            long total = sistema.getTotalMemorySize();
            long libre = sistema.getFreeMemorySize();
            if (total > 0 && libre >= 0 && libre <= total) {
                long usada = total - libre;
                memoria = new Memoria(usada / BYTES_POR_MIB, total / BYTES_POR_MIB, 100.0 * usada / total);
            }
        }

        Duration tiempoActivo = Duration.ofMillis(ManagementFactory.getRuntimeMXBean().getUptime());
        return new Lectura(cpuPorcentaje, memoria, tiempoActivo, baseDisponible, OffsetDateTime.now(reloj),
                consultarUltimoRespaldo(baseDisponible));
    }

    // Comprueba la conexión sin mostrar detalles internos de un error
    private boolean comprobarBaseDeDatos() {
        try (var conexion = datos.getConnection()) {
            return conexion.isValid(2);
        } catch (SQLException e) {
            return false;
        }
    }

    // Muestra la fecha de la última copia en la zona horaria de MADERPRO
    private ResumenRespaldo consultarUltimoRespaldo(boolean baseDisponible) {
        if (!baseDisponible) {
            return RESPALDO_NO_DISPONIBLE;
        }
        try {
            return respaldos.findFirstByOrderByCreadoEnUtcDescArchivoDesc()
                    .map(respaldo -> new ResumenRespaldo(true, respaldo.getArchivo(),
                            respaldo.getCreadoEnUtc().atOffset(ZoneOffset.UTC)
                                    .atZoneSameInstant(reloj.getZone()).toOffsetDateTime()))
                    .orElse(SIN_RESPALDOS);
        } catch (DataAccessException e) {
            return RESPALDO_NO_DISPONIBLE;
        }
    }

    public record Lectura(Double cpuPorcentaje, Memoria memoria, Duration tiempoActivo,
                          boolean baseDisponible, OffsetDateTime fecha, ResumenRespaldo respaldo) {}

    public record Memoria(double usadaMiB, double totalMiB, double porcentaje) {}

    public record ResumenRespaldo(boolean disponible, String archivo, OffsetDateTime fecha) {}
}
