package sistema_maderera.service;

import com.sun.management.OperatingSystemMXBean;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.lang.management.ManagementFactory;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;

@Service
public class MonitoreoPlataformaService {
    private static final double BYTES_POR_MIB = 1024.0 * 1024;

    private final DataSource datos;
    private final Clock reloj;

    public MonitoreoPlataformaService(DataSource datos, Clock reloj) {
        this.datos = datos;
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
        return new Lectura(cpuPorcentaje, memoria, tiempoActivo, baseDisponible, OffsetDateTime.now(reloj));
    }

    // Comprueba la conexión sin mostrar detalles internos de un error
    private boolean comprobarBaseDeDatos() {
        try (var conexion = datos.getConnection()) {
            return conexion.isValid(2);
        } catch (SQLException e) {
            return false;
        }
    }

    public record Lectura(Double cpuPorcentaje, Memoria memoria, Duration tiempoActivo,
                          boolean baseDisponible, OffsetDateTime fecha) {}

    public record Memoria(double usadaMiB, double totalMiB, double porcentaje) {}
}
