package sistema_maderera.service;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sistema_maderera.entity.UsuarioTotp;
import sistema_maderera.exception.ReglaNegocioException;
import sistema_maderera.repository.UsuarioRepository;
import sistema_maderera.repository.UsuarioTotpRepository;
import sistema_maderera.security.InicioSesionBloqueadoException;
import sistema_maderera.security.UsuarioPrincipal;
import sistema_maderera.security.VerificacionTotpPendiente;
import sistema_maderera.service.IntentosInicioSesionService.ClaveIntento;
import sistema_maderera.service.VinculacionTotpService.Preparacion;

@Service
public class VerificacionTotpService {
    private static final Duration VIGENCIA_DESAFIO = Duration.ofMinutes(5);
    private static final int TAMANO_NONCE = 12;
    private final UsuarioTotpRepository vinculaciones;
    private final UsuarioRepository usuarios;
    private final PasswordEncoder encoder;
    private final VinculacionTotpService totp;
    private final IntentosInicioSesionService intentos;
    private final Clock reloj;
    private final SecretKeySpec llave;
    private final SecureRandom aleatorio = new SecureRandom();

    public VerificacionTotpService(UsuarioTotpRepository vinculaciones, UsuarioRepository usuarios,
            PasswordEncoder encoder, VinculacionTotpService totp, IntentosInicioSesionService intentos, Clock reloj,
            @Value("${maderpro.totp.clave:}") String clave) {
        this.vinculaciones = vinculaciones;
        this.usuarios = usuarios;
        this.encoder = encoder;
        this.totp = totp;
        this.intentos = intentos;
        this.reloj = reloj;
        this.llave = clave.isBlank() ? null : cargarLlave(clave);
    }

    public boolean disponible() { return llave != null; }

    public boolean activa(Long usuarioId) { return vinculaciones.existsById(usuarioId); }

    public Authentication exigirCodigo(Authentication autenticacion) {
        var principal = (UsuarioPrincipal) autenticacion.getPrincipal();
        if (activa(principal.getDatos().usuarioId())) {
            return new VerificacionTotpPendiente(principal, reloj.instant().plus(VIGENCIA_DESAFIO));
        }
        return autenticacion;
    }

    public boolean desafioVigente(VerificacionTotpPendiente pendiente) {
        return reloj.instant().isBefore(pendiente.venceEn());
    }

    @Transactional
    public void activar(UsuarioPrincipal actor, Preparacion preparacion, String contrasena, String codigo) {
        if (!disponible()) {
            throw new ReglaNegocioException("La verificación no está configurada. Comunícate con soporte.");
        }
        Long usuarioId = actor.getDatos().usuarioId();
        if (preparacion == null || !totp.vigente(preparacion, usuarioId)) {
            throw new ReglaNegocioException("El QR venció. Genera uno nuevo.");
        }
        var usuario = usuarios.bloquearPorId(usuarioId)
                .orElseThrow(() -> new ReglaNegocioException("La cuenta ya no está disponible."));
        if (activa(usuarioId)) {
            throw new ReglaNegocioException("La verificación ya está activada.");
        }
        var intento = new ClaveIntento("activar-totp", usuarioId.toString());
        comprobarBloqueo(intento);
        if (contrasena == null || contrasena.length() > 72
                || contrasena.getBytes(StandardCharsets.UTF_8).length > 72
                || !encoder.matches(contrasena, usuario.getPassword())) {
            registrarFallo(intento);
            throw new ReglaNegocioException("La contraseña actual no es correcta.");
        }
        var paso = totp.pasoValido(preparacion.secreto(), codigo, -1);
        if (paso.isEmpty()) {
            registrarFallo(intento);
            throw new ReglaNegocioException("El código no es válido o venció.");
        }
        byte[] nonce = new byte[TAMANO_NONCE];
        aleatorio.nextBytes(nonce);
        byte[] cifrado = transformar(Cipher.ENCRYPT_MODE, usuarioId, nonce,
                preparacion.secreto().getBytes(StandardCharsets.US_ASCII));
        byte[] almacenado = ByteBuffer.allocate(nonce.length + cifrado.length).put(nonce).put(cifrado).array();
        vinculaciones.save(new UsuarioTotp(usuario, almacenado, paso.getAsLong()));
        usuario.setVersionAcceso(usuario.getVersionAcceso() + 1);
        intentos.reiniciar(intento);
    }

    @Transactional
    public boolean verificar(Long usuarioId, String codigo) {
        var registro = vinculaciones.bloquearPorUsuarioId(usuarioId)
                .orElseThrow(() -> new ReglaNegocioException("La verificación ya no está disponible."));
        var intento = new ClaveIntento("verificar-totp", usuarioId.toString());
        comprobarBloqueo(intento);

        ByteBuffer almacenado = ByteBuffer.wrap(registro.getSecretoCifrado());
        byte[] nonce = new byte[TAMANO_NONCE];
        almacenado.get(nonce);
        byte[] cifrado = new byte[almacenado.remaining()];
        almacenado.get(cifrado);
        String secreto = new String(transformar(Cipher.DECRYPT_MODE, usuarioId, nonce, cifrado), StandardCharsets.US_ASCII);
        var paso = totp.pasoValido(secreto, codigo, registro.getUltimoPaso());
        if (paso.isEmpty()) {
            registrarFallo(intento);
            return false;
        }
        registro.setUltimoPaso(paso.getAsLong());
        intentos.reiniciar(intento);
        return true;
    }

    private void registrarFallo(ClaveIntento intento) {
        intentos.registrarFallo(intento);
        comprobarBloqueo(intento);
    }

    private void comprobarBloqueo(ClaveIntento intento) {
        Duration restante = intentos.tiempoRestante(intento);
        if (!restante.isZero()) {
            throw new InicioSesionBloqueadoException(restante);
        }
    }

    private byte[] transformar(int modo, Long usuarioId, byte[] nonce, byte[] datos) {
        if (!disponible()) {
            throw new ReglaNegocioException("La verificación no está configurada. Comunícate con soporte.");
        }
        try {
            Cipher cifrador = Cipher.getInstance("AES/GCM/NoPadding");
            cifrador.init(modo, llave, new GCMParameterSpec(128, nonce));
            cifrador.updateAAD(ByteBuffer.allocate(Long.BYTES).putLong(usuarioId).array());
            return cifrador.doFinal(datos);
        } catch (GeneralSecurityException e) {
            throw new ReglaNegocioException("No se pudo comprobar la vinculación. Comunícate con soporte.");
        }
    }

    private SecretKeySpec cargarLlave(String clave) {
        try {
            byte[] bytes = Base64.getDecoder().decode(clave.strip());
            if (bytes.length == 32) {
                return new SecretKeySpec(bytes, "AES");
            }
        } catch (IllegalArgumentException e) {
            // El mensaje de configuración se mantiene sin mostrar la clave
        }
        throw new IllegalArgumentException("MADERPRO_TOTP_KEY debe contener 32 bytes codificados en Base64.");
    }
}
