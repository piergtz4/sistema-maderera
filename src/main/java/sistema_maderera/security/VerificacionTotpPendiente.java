package sistema_maderera.security;

import java.time.Instant;
import java.util.List;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

public final class VerificacionTotpPendiente extends AbstractAuthenticationToken {
    public static final String AUTORIDAD = "VERIFICACION_TOTP_PENDIENTE";
    private final UsuarioPrincipal usuario;
    private final Instant venceEn;

    public VerificacionTotpPendiente(UsuarioPrincipal usuario, Instant venceEn) {
        super(List.of(new SimpleGrantedAuthority(AUTORIDAD)));
        this.usuario = usuario;
        this.venceEn = venceEn;
        super.setAuthenticated(true);
    }

    public Instant venceEn() { return venceEn; }
    @Override public UsuarioPrincipal getPrincipal() { return usuario; }
    @Override public Object getCredentials() { return null; }
}
