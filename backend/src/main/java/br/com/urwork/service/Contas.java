package br.com.urwork.service;

import br.com.urwork.dto.CadastroConta;
import br.com.urwork.dto.DadosPerfil;
import br.com.urwork.dto.PerfilConta;
import br.com.urwork.entity.Usuario;
import br.com.urwork.repository.Usuarios;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class Contas {
    private final Usuarios usuarios;
    private final PasswordEncoder encoder;

    Contas(Usuarios usuarios, PasswordEncoder encoder) {
        this.usuarios = usuarios;
        this.encoder = encoder;
    }

    public static String normalizarEmail(String email) { return email.strip().toLowerCase(Locale.ROOT); }

    public void cadastrar(CadastroConta dados) {
        var perfil = ValidacaoPerfil.validar(dados.perfil());
        usuarios.saveAndFlush(new Usuario(dados.username().strip(), normalizarEmail(dados.email()),
                encoder.encode(dados.password()), perfil));
    }

    public void completarPerfil(String email, DadosPerfil dados) {
        if (usuarios.completarPerfil(email, ValidacaoPerfil.validar(dados)) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Perfil já preenchido.");
        }
    }

    public PerfilConta sessao(String email) {
        return usuarios.findByEmail(email).map(u -> new PerfilConta(u.username(), u.email(), u.perfilCompleto()))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }
}
