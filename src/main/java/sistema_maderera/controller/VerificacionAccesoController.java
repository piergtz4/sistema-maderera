package sistema_maderera.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import sistema_maderera.exception.ReglaNegocioException;
import sistema_maderera.security.InicioSesionBloqueadoException;
import sistema_maderera.security.VerificacionTotpPendiente;
import sistema_maderera.service.VerificacionTotpService;

@Controller
public class VerificacionAccesoController {
    private final VerificacionTotpService totp;
    private final SecurityContextRepository contextos;

    public VerificacionAccesoController(VerificacionTotpService totp,
            @Qualifier("contextosEmpresa") SecurityContextRepository contextos) {
        this.totp = totp;
        this.contextos = contextos;
    }

    @GetMapping("/verificar-acceso")
    public String mostrar(Authentication autenticacion, HttpServletRequest request) {
        return autenticacion instanceof VerificacionTotpPendiente pendiente && totp.desafioVigente(pendiente)
                ? "verificar-acceso" : reiniciarVerificacion(request);
    }

    @PostMapping("/verificar-acceso")
    public String verificar(Authentication autenticacion, @RequestParam(required = false) String codigo,
            HttpServletRequest request, HttpServletResponse response, Model model) {
        if (!(autenticacion instanceof VerificacionTotpPendiente pendiente) || !totp.desafioVigente(pendiente)) {
            return reiniciarVerificacion(request);
        }
        var usuario = pendiente.getPrincipal();
        try {
            if (totp.verificar(usuario.getDatos().usuarioId(), codigo)) {
                request.changeSessionId();
                var contexto = SecurityContextHolder.createEmptyContext();
                contexto.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                        usuario, null, usuario.getAuthorities()));
                SecurityContextHolder.setContext(contexto);
                contextos.saveContext(contexto, request, response);
                return "redirect:/dashboard";
            }
            model.addAttribute("error", "El código es incorrecto, venció o ya se usó.");
        } catch (InicioSesionBloqueadoException bloqueo) {
            long minutos = Math.max(1, (bloqueo.getTiempoRestante().toMillis() + 59_999) / 60_000);
            model.addAttribute("error", "Demasiados intentos. Vuelve a intentarlo en "
                    + minutos + (minutos == 1 ? " minuto." : " minutos."));
            response.setStatus(429);
        } catch (ReglaNegocioException e) {
            model.addAttribute("error", e.getMessage());
        }
        return "verificar-acceso";
    }

    private String reiniciarVerificacion(HttpServletRequest request) {
        var sesion = request.getSession(false);
        if (sesion != null) {
            sesion.invalidate();
        }
        SecurityContextHolder.clearContext();
        return "redirect:/?verificacionVencida";
    }
}
