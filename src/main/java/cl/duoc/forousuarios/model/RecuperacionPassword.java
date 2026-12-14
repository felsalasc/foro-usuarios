package cl.duoc.forousuarios.model;

import jakarta.persistence.*;
import org.hibernate.type.NumericBooleanConverter;
import java.time.OffsetDateTime;

@Entity
@Table(name="RECUPERACIONES_PASSWORD",uniqueConstraints=@UniqueConstraint(name="UK_RECUP_TOKEN",columnNames="TOKEN_HASH"))
public class RecuperacionPassword {
    @Id @Column(name="USUARIO_ID",precision=19,scale=0) private Long usuarioId;
    @MapsId @OneToOne(fetch=FetchType.LAZY,optional=false)
    @JoinColumn(name="USUARIO_ID",foreignKey=@ForeignKey(name="FK_RECUP_USUARIO")) private Usuario usuario;
    @Column(name="TOKEN_HASH",nullable=false,length=64) private String tokenHash;
    @Column(name="CREDENCIAL_MARCA",nullable=false,length=43) private String credencialMarca;
    @Column(name="CORREO",nullable=false,length=254) private String correo;
    @Column(name="EXPIRA_EN",nullable=false) private OffsetDateTime expiraEn;
    @Column(name="SOLICITADA_EN",nullable=false) private OffsetDateTime solicitadaEn;
    @Convert(converter=NumericBooleanConverter.class)
    @Column(name="USADA",nullable=false,precision=1,scale=0) private boolean usada;
    protected RecuperacionPassword() {}
    public RecuperacionPassword(Usuario usuario){this.usuario=usuario;this.usuarioId=usuario.getId();}
    public void renovar(String hash,String marca,String correo,OffsetDateTime now){
        this.tokenHash=hash;this.credencialMarca=marca;this.correo=correo;
        this.solicitadaEn=now;this.expiraEn=now.plusMinutes(15);this.usada=false;
    }
    public Long getUsuarioId(){return usuarioId;}
    public String getTokenHash(){return tokenHash;}
    public String getCredencialMarca(){return credencialMarca;}
    public String getCorreo(){return correo;}
    public OffsetDateTime getExpiraEn(){return expiraEn;}
    public OffsetDateTime getSolicitadaEn(){return solicitadaEn;}
    public boolean isUsada(){return usada;}
    public void consumir(){usada=true;}
}
