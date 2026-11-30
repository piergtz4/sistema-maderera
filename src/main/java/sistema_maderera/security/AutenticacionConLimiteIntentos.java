package sistema_maderera.security;

import java.util.List;
import java.util.stream.IntStream;
import org.springframework.security.authentication.AccountStatusException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.WebAuthenticationDetails;
import sistema_maderera.service.IntentosInicioSesionService;
import sistema_maderera.service.IntentosInicioSesionService.ClaveIntento;

public final class AutenticacionConLimiteIntentos implements AuthenticationManager {
    private final AuthenticationManager autenticacion;
    private final IntentosInicioSesionService intentos;
    private final String acceso;

    private final List<Object> turnos = IntStream.range(0, 64)
            .mapToObj(indice -> new Object()).toList();

    public AutenticacionConLimiteIntentos(AuthenticationManager autenticacion,
            IntentosInicioSesionService intentos, String acceso) {
        this.autenticacion = autenticacion;
        this.intentos = intentos;
        this.acceso = acceso;
    }

    @Override
    public Authentication authenticate(Authentication solicitud) {
        if (!(solicitud.getDetails() instanceof WebAuthenticationDetails detalles)
                || detalles.getSessionId() == null) {
            throw new AuthenticationServiceException("Se requiere una sesión para iniciar sesión.");
        }

        ClaveIntento clave = new ClaveIntento(acceso, detalles.getSessionId());
        int turno = Math.floorMod(clave.hashCode(), turnos.size());
        synchronized (turnos.get(turno)) {
            comprobarBloqueo(clave);
            try {
                Authentication resultado = autenticacion.authenticate(solicitud);
                intentos.reiniciar(clave);
                return resultado;
            } catch (BadCredentialsException | AccountStatusException fallo) {
                intentos.registrarFallo(clave);
                comprobarBloqueo(clave);
                throw fallo;
            }
        }
    }

    private void comprobarBloqueo(ClaveIntento clave) {
        var restante = intentos.tiempoRestante(clave);
        if (!restante.isZero()) {
            throw new InicioSesionBloqueadoException(restante);
        }
    }
}
