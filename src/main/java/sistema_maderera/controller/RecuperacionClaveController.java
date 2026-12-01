package sistema_maderera.controller;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import sistema_maderera.exception.ReglaNegocioException;
import sistema_maderera.service.CorreoRecuperacionService;
import sistema_maderera.service.RecuperacionClaveService;

@Controller
public class RecuperacionClaveController {
    private static final String VISTA = "recuperacion-clave";
    private final CorreoRecuperacionService correo;
    private final RecuperacionClaveService recuperaciones;

    public RecuperacionClaveController(CorreoRecuperacionService correo, RecuperacionClaveService recuperaciones) {
        this.correo = correo;
        this.recuperaciones = recuperaciones;
    }

    @GetMapping("/recuperar-clave")
    public String mostrarSolicitud(Model model) {
        model.addAttribute("restablecer", false);
        model.addAttribute("correoDisponible", correo.disponible());
        return VISTA;
    }

    @PostMapping("/recuperar-clave")
    public String solicitar(@RequestParam(defaultValue = "") String usuario,
            @RequestParam(defaultValue = "") String email, RedirectAttributes redirect) {
        if (!usuario.isBlank() && usuario.length() <= 50 && !email.isBlank() && email.length() <= 150) {
            correo.solicitar(usuario, email);
        }
        redirect.addFlashAttribute("solicitudRecibida", true);
        return "redirect:/recuperar-clave";
    }

    @GetMapping("/restablecer-clave")
    public String mostrarRestablecimiento(@RequestParam(required = false) String token,
            HttpServletResponse response, Model model) {
        response.setHeader("Referrer-Policy", "no-referrer");
        return formularioRestablecimiento(token, recuperaciones.enlaceValido(token), model);
    }

    @PostMapping("/restablecer-clave")
    public String restablecer(@RequestParam(required = false) String token,
            @RequestParam(defaultValue = "") String nueva, @RequestParam(defaultValue = "") String confirmacion,
            HttpServletResponse response, Model model) {
        response.setHeader("Referrer-Policy", "no-referrer");
        try {
            if (recuperaciones.restablecer(token, nueva, confirmacion)) {
                return "redirect:/?clave";
            }
        } catch (ReglaNegocioException e) {
            model.addAttribute("error", e.getMessage());
            return formularioRestablecimiento(token, recuperaciones.enlaceValido(token), model);
        }
        return formularioRestablecimiento(token, false, model);
    }

    private String formularioRestablecimiento(String token, boolean valido, Model model) {
        model.addAttribute("restablecer", true);
        model.addAttribute("enlaceValido", valido);
        if (valido) {
            model.addAttribute("token", token);
        }
        return VISTA;
    }
}
