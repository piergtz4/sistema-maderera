package sistema_maderera.security;

import java.time.Duration;
import org.springframework.security.core.AuthenticationException;

public class InicioSesionBloqueadoException extends AuthenticationException {
    private final Duration tiempoRestante;

    public InicioSesionBloqueadoException(Duration tiempoRestante) {
        super("Demasiados intentos de inicio de sesión");
        this.tiempoRestante = tiempoRestante;
    }

    public Duration getTiempoRestante() {
        return tiempoRestante;
    }
}