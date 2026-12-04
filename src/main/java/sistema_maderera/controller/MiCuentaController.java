package sistema_maderera.controller;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import sistema_maderera.dto.CambioClaveForm;
import sistema_maderera.exception.ReglaNegocioException;
import sistema_maderera.security.InicioSesionBloqueadoException;
import sistema_maderera.security.UsuarioPrincipal;
import sistema_maderera.service.UsuarioGestionService;
import sistema_maderera.service.VerificacionTotpService;
import sistema_maderera.service.VinculacionTotpService;
import sistema_maderera.service.VinculacionTotpService.Preparacion;

@Controller
public class MiCuentaController {
    private static final String PREPARACION_TOTP = "preparacionTotp";
    private final UsuarioGestionService usuarios;
    private final VinculacionTotpService totp;
    private final VerificacionTotpService verificacion;

    public MiCuentaController(UsuarioGestionService usuarios, VinculacionTotpService totp,
            VerificacionTotpService verificacion) {
        this.usuarios = usuarios;
        this.totp = totp;
        this.verificacion = verificacion;
    }

    @GetMapping("/mi-cuenta")
    public String mostrar(@AuthenticationPrincipal UsuarioPrincipal actor, HttpSession sesion, Model model) {
        return vistaCuenta(actor, sesion, model);
    }

    @PostMapping("/mi-cuenta/verificacion/preparar")
    public String prepararVerificacion(@AuthenticationPrincipal UsuarioPrincipal actor, HttpSession sesion) {
        Long usuarioId = actor.getDatos().usuarioId();
        if (verificacion.disponible() && !verificacion.activa(usuarioId)) {
            sesion.setAttribute(PREPARACION_TOTP, totp.preparar(usuarioId));
        }
        return "redirect:/mi-cuenta";
    }

    @PostMapping("/mi-cuenta/verificacion/activar")
    public String activarVerificacion(@AuthenticationPrincipal UsuarioPrincipal actor, HttpSession sesion,
            @RequestParam(required = false) String actual, @RequestParam(required = false) String codigo, Model model) {
        try {
            verificacion.activar(actor, preparacionActual(actor, sesion), actual, codigo);
            sesion.invalidate();
            SecurityContextHolder.clearContext();
            return "redirect:/?totp";
        } catch (InicioSesionBloqueadoException e) {
            model.addAttribute("errorTotp", "Demasiados intentos. Espera unos minutos antes de intentar de nuevo.");
        } catch (ReglaNegocioException e) {
            model.addAttribute("errorTotp", e.getMessage());
        }
        return vistaCuenta(actor, sesion, model);
    }

    @GetMapping(value = "/mi-cuenta/verificacion/qr", produces = MediaType.IMAGE_PNG_VALUE)
    @ResponseBody
    public ResponseEntity<byte[]> qrVerificacion(@AuthenticationPrincipal UsuarioPrincipal actor,
            HttpSession sesion, Model model) {
        Preparacion preparacion = preparacionActual(actor, sesion);
        if (preparacion == null || verificacion.activa(actor.getDatos().usuarioId())) {
            return ResponseEntity.notFound().cacheControl(CacheControl.noStore()).build();
        }
        String etiqueta = "%s / %s (%s)".formatted(
                model.getAttribute("empresaNombre"), model.getAttribute("rol"), actor.getUsername());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_PNG)
                .body(totp.generarQr(preparacion, etiqueta));
    }

    @PostMapping("/mi-cuenta/clave")
    public String cambiarClave(@AuthenticationPrincipal UsuarioPrincipal actor,
            @Valid @ModelAttribute("clave") CambioClaveForm form, BindingResult errores,
            HttpSession sesion, Model model) {
        if (!errores.hasErrors()) {
            try {
                usuarios.cambiarClave(actor.getDatos().usuarioId(), form);
                sesion.invalidate();
                SecurityContextHolder.clearContext();
                return "redirect:/?clave";
            } catch (ReglaNegocioException e) {
                errores.reject("negocio", e.getMessage());
            }
        }
        return vistaCuenta(actor, sesion, model);
    }

    private String vistaCuenta(UsuarioPrincipal actor, HttpSession sesion, Model model) {
        if (!model.containsAttribute("clave")) {
            model.addAttribute("clave", new CambioClaveForm());
        }
        boolean activa = verificacion.activa(actor.getDatos().usuarioId());
        model.addAttribute("verificacionActiva", activa);
        model.addAttribute("verificacionDisponible", verificacion.disponible());
        model.addAttribute("qrDisponible", !activa && preparacionActual(actor, sesion) != null);
        return "mi-cuenta";
    }

    private Preparacion preparacionActual(UsuarioPrincipal actor, HttpSession sesion) {
        if (sesion.getAttribute(PREPARACION_TOTP) instanceof Preparacion preparacion
                && totp.vigente(preparacion, actor.getDatos().usuarioId())) {
            return preparacion;
        }
        return null;
    }
}
