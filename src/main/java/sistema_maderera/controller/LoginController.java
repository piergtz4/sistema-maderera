package sistema_maderera.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import sistema_maderera.security.VerificacionTotpPendiente;
import sistema_maderera.service.IntentosInicioSesionService;
import sistema_maderera.service.IntentosInicioSesionService.ClaveIntento;

@Controller
public class LoginController {
    private final IntentosInicioSesionService intentos;

    public LoginController(IntentosInicioSesionService intentos) {
        this.intentos = intentos;
    }

    @GetMapping("/")
    public String mostrarLogin(Authentication authentication, HttpServletRequest request, Model model) {
        if (authentication instanceof VerificacionTotpPendiente) {
            return "redirect:/verificar-acceso";
        }
        if (authentication != null && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken)) {
            return "redirect:/dashboard";
        }
        HttpSession sesion = request.getSession(false);
        if (sesion != null) {
            long restante = intentos.tiempoRestante(new ClaveIntento("empresa", sesion.getId())).toMillis();
            if (restante > 0) {
                model.addAttribute("bloqueoRestanteMs", restante);
            }
        }
        return "login";
    }
}
