package sistema_maderera.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class IntentosInicioSesionService {
    private static final int LIMITE_FALLOS = 3;
    private static final Duration VENTANA_INTENTOS = Duration.ofMinutes(5);
    private static final Duration DURACION_BLOQUEO = Duration.ofMinutes(5);
    private static final Duration INTERVALO_LIMPIEZA = Duration.ofMinutes(1);

    private final Clock reloj;
    private final Map<ClaveIntento, EstadoIntentos> intentos = new HashMap<>();
    private Instant proximaLimpieza = Instant.MIN;

    // Recibe el reloj para saber cuándo empiezan y terminan los plazos
    public IntentosInicioSesionService(Clock reloj) {
        this.reloj = reloj;
    }

    // Cuenta un fallo del navegador y aplica la espera al llegar al límite
    public synchronized void registrarFallo(ClaveIntento clave) {
        Instant ahora = reloj.instant();
        if (!ahora.isBefore(proximaLimpieza)) {
            intentos.values().removeIf(estado -> !ahora.isBefore(estado.vence()));
            proximaLimpieza = ahora.plus(INTERVALO_LIMPIEZA);
        }

        EstadoIntentos anterior = intentos.get(clave);
        if (anterior != null && !ahora.isBefore(anterior.vence())) {
            anterior = null;
        }
        if (anterior != null && anterior.bloqueadoHasta() != null) {
            return;
        }

        int fallos = anterior == null ? 1 : anterior.fallos() + 1;
        Instant inicio = anterior == null ? ahora : anterior.inicioVentana();
        Instant finBloqueo = fallos >= LIMITE_FALLOS ? ahora.plus(DURACION_BLOQUEO) : null;
        intentos.put(clave, new EstadoIntentos(fallos, inicio, finBloqueo));
    }

    // Devuelve cuánto falta para que termine la espera
    public synchronized Duration tiempoRestante(ClaveIntento clave) {
        Instant ahora = reloj.instant();
        EstadoIntentos estado = intentos.get(clave);
        if (estado == null) {
            return Duration.ZERO;
        }
        if (!ahora.isBefore(estado.vence())) {
            intentos.remove(clave);
            return Duration.ZERO;
        }
        return estado.bloqueadoHasta() == null
                ? Duration.ZERO : Duration.between(ahora, estado.bloqueadoHasta());
    }

    // Borra el contador del navegador cuando el usuario logra entrar
    public synchronized void reiniciar(ClaveIntento clave) {
        intentos.remove(clave);
    }

    // Guarda cuántos fallos van, cuándo empezó el conteo y cuándo termina el bloqueo
    private record EstadoIntentos(
        int fallos,
        Instant inicioVentana,
        Instant bloqueadoHasta
    ) {
        // Indica cuándo se puede descartar el contador
        private Instant vence() {
            return bloqueadoHasta == null ? inicioVentana.plus(VENTANA_INTENTOS) : bloqueadoHasta;
        }
    }

    // Identifica el acceso y la sesión a los que corresponde el contador
    public record ClaveIntento(String acceso, String sesion) {}
}
