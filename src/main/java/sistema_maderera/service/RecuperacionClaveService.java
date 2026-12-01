package sistema_maderera.service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sistema_maderera.entity.RecuperacionClave;
import sistema_maderera.entity.Usuario;
import sistema_maderera.exception.ReglaNegocioException;
import sistema_maderera.repository.EmpresaRepository;
import sistema_maderera.repository.RecuperacionClaveRepository;
import sistema_maderera.repository.UsuarioRepository;

import static sistema_maderera.security.UsuarioPrincipal.huellaClave;

@Service
@Transactional(readOnly = true)
public class RecuperacionClaveService {
    private static final Duration VIGENCIA = Duration.ofMinutes(15);
    private static final Duration PAUSA_ENTRE_ENVIOS = Duration.ofMinutes(1);
    private static final Pattern FORMATO_TOKEN = Pattern.compile("[A-Za-z0-9_-]{43}");
    private final SecureRandom aleatorio = new SecureRandom();
    private final UsuarioRepository usuarios;
    private final EmpresaRepository empresas;
    private final RecuperacionClaveRepository recuperaciones;
    private final PoliticaContrasenaService contrasenas;
    private final PasswordEncoder encoder;
    private final Clock reloj;

    public RecuperacionClaveService(UsuarioRepository usuarios, EmpresaRepository empresas,
            RecuperacionClaveRepository recuperaciones, PoliticaContrasenaService contrasenas, PasswordEncoder encoder,
            Clock reloj) {
        this.usuarios = usuarios;
        this.empresas = empresas;
        this.recuperaciones = recuperaciones;
        this.contrasenas = contrasenas;
        this.encoder = encoder;
        this.reloj = reloj;
    }

    // Prepara el enlace del administrador general para el correo registrado de su empresa
    @Transactional
    public Optional<Envio> prepararEnvio(String nombreUsuario, String correo) {
        String login = nombreUsuario.strip().toLowerCase(Locale.ROOT);
        var cuenta = usuarios.buscarIdPorUsuario(login).flatMap(this::bloquearCuenta)
                .filter(usuario -> usuario.getUsuario().equalsIgnoreCase(login))
                .filter(this::permiteRecuperacion)
                .filter(usuario -> correo.strip().equalsIgnoreCase(usuario.getEmpresa().getEmail()));
        if (cuenta.isEmpty()) {
            return Optional.empty();
        }

        Usuario usuario = cuenta.orElseThrow();
        Instant ahora = reloj.instant();
        RecuperacionClave recuperacion = recuperaciones.bloquearPorUsuarioId(usuario.getId())
                .orElseGet(() -> new RecuperacionClave(usuario));
        if (recuperacion.getSolicitadoEn() != null
                && ahora.isBefore(recuperacion.getSolicitadoEn().plus(PAUSA_ENTRE_ENVIOS))) {
            return Optional.empty();
        }

        byte[] bytes = new byte[32];
        aleatorio.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        recuperacion.actualizar(huellaClave(token), huellaCuenta(usuario), ahora, ahora.plus(VIGENCIA));
        recuperaciones.save(recuperacion);
        return Optional.of(new Envio(usuario.getEmpresa().getEmail(), token, VIGENCIA.toMinutes()));
    }

    // Muestra el formulario solo mientras el enlace siga vigente
    public boolean enlaceValido(String token) {
        return validarFormato(token)
                && recuperaciones.findByHuellaToken(huellaClave(token)).filter(this::vigente).isPresent();
    }

    // Cambia la contraseña y consume el enlace en la misma transacción
    @Transactional
    public boolean restablecer(String token, String nueva, String confirmacion) {
        if (!validarFormato(token)) {
            return false;
        }
        String huellaToken = huellaClave(token);
        var cuenta = recuperaciones.buscarUsuarioId(huellaToken).flatMap(this::bloquearCuenta);
        if (cuenta.isEmpty()) {
            return false;
        }
        Usuario usuario = cuenta.orElseThrow();
        var enlace = recuperaciones.bloquearPorUsuarioId(usuario.getId())
                .filter(registro -> registro.getHuellaToken().equals(huellaToken)).filter(this::vigente);
        if (enlace.isEmpty()) {
            return false;
        }

        contrasenas.validar(nueva, confirmacion);
        if (encoder.matches(nueva, usuario.getPassword())) {
            throw new ReglaNegocioException("La nueva contraseña debe ser diferente de la actual.");
        }
        usuario.setPassword(encoder.encode(nueva));
        recuperaciones.delete(enlace.orElseThrow());
        return true;
    }

    private boolean vigente(RecuperacionClave enlace) {
        Usuario usuario = enlace.getUsuario();
        return reloj.instant().isBefore(enlace.getVenceEn()) && permiteRecuperacion(usuario)
                && enlace.getHuellaCuenta().equals(huellaCuenta(usuario));
    }

    private boolean permiteRecuperacion(Usuario usuario) {
        String correo = usuario.getEmpresa().getEmail();
        return "ADMINISTRADOR_GENERAL".equals(usuario.getRol()) && correo != null && !correo.isBlank()
                && Boolean.TRUE.equals(usuario.getEstado()) && Boolean.TRUE.equals(usuario.getEmpresa().getEstado())
                && usuario.getEmpresa().getPlanComercial() != null;
    }

    private Optional<Usuario> bloquearCuenta(Long id) {
        return usuarios.buscarEmpresaId(id).flatMap(empresas::bloquearParaUsuarios)
                .flatMap(empresa -> usuarios.bloquearPorId(id)
                        .filter(usuario -> usuario.getEmpresa().getId().equals(empresa.getId())));
    }

    private boolean validarFormato(String token) {
        return token != null && token.length() == 43 && FORMATO_TOKEN.matcher(token).matches();
    }

    private String huellaCuenta(Usuario usuario) {
        return huellaClave(usuario.getPassword() + "\n" + usuario.getEmpresa().getEmail() + "\n" + usuario.getVersionAcceso()
                + "\n" + usuario.getEmpresa().getVersionAcceso());
    }

    public record Envio(String destinatario, String token, long vigenciaMinutos) {}
}
