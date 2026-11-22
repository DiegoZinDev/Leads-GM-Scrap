package br.com.urwork.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "usuario")
public class Usuario {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_usuario")
    private Long id;

    private String username;
    private String email;
    private String senha;
    private String token;
    @Embedded private PerfilUsuario perfil;

    protected Usuario() {}
    public Usuario(String username, String email, String senha, PerfilUsuario perfil) {
        this.username = username;
        this.email = email;
        this.senha = senha;
        this.perfil = perfil;
    }

    public String username() { return username; }
    public String email() { return email; }
    public String senha() { return senha; }
    public boolean perfilCompleto() { return perfil != null && perfil.cpf() != null; }
}
