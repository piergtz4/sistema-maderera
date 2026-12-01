package sistema_maderera.entity;

import jakarta.persistence.*;
import java.time.Instant;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

@Entity
@Table(name = "recuperaciones_clave")
public class RecuperacionClave {
    @Id
    private Long usuarioId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Usuario usuario;

    @Column(name = "huella_token", nullable = false, unique = true, length = 64)
    private String huellaToken;

    @Column(name = "huella_cuenta", nullable = false, length = 64)
    private String huellaCuenta;

    @Column(name = "solicitado_en", nullable = false)
    private Instant solicitadoEn;

    @Column(name = "vence_en", nullable = false)
    private Instant venceEn;

    protected RecuperacionClave() {}

    public RecuperacionClave(Usuario usuario) {
        this.usuario = usuario;
    }

    public void actualizar(String huellaToken, String huellaCuenta, Instant solicitadoEn, Instant venceEn) {
        this.huellaToken = huellaToken;
        this.huellaCuenta = huellaCuenta;
        this.solicitadoEn = solicitadoEn;
        this.venceEn = venceEn;
    }

    public Usuario getUsuario() { return usuario; }
    public String getHuellaToken() { return huellaToken; }
    public String getHuellaCuenta() { return huellaCuenta; }
    public Instant getSolicitadoEn() { return solicitadoEn; }
    public Instant getVenceEn() { return venceEn; }
}
