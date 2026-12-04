package sistema_maderera.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

@Entity
@Table(name = "usuario_totp")
public class UsuarioTotp {
    @Id
    private Long usuarioId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", foreignKey = @jakarta.persistence.ForeignKey(name = "fk_usuario_totp_usuario"))
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Usuario usuario;

    @Column(nullable = false, length = 128)
    private byte[] secretoCifrado;

    @Column(nullable = false)
    private long ultimoPaso;

    protected UsuarioTotp() {}

    public UsuarioTotp(Usuario usuario, byte[] secretoCifrado, long ultimoPaso) {
        this.usuario = usuario;
        this.secretoCifrado = secretoCifrado;
        this.ultimoPaso = ultimoPaso;
    }

    public byte[] getSecretoCifrado() { return secretoCifrado; }
    public long getUltimoPaso() { return ultimoPaso; }
    public void setUltimoPaso(long ultimoPaso) { this.ultimoPaso = ultimoPaso; }
}
