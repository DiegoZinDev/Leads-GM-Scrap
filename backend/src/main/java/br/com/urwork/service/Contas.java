package br.com.urwork.service;

import br.com.urwork.dto.CadastroConta;
import br.com.urwork.dto.DadosPerfil;
import br.com.urwork.dto.DisponibilidadeConta;
import br.com.urwork.dto.PerfilConta;
import br.com.urwork.repository.ConsultaUsuarios;
import br.com.urwork.repository.Usuarios;
import java.util.Locale;
import java.util.function.Supplier;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.sqlite.SQLiteErrorCode;
import org.sqlite.SQLiteException;

@Service
public class Contas {
    private final Usuarios usuarios;
    private final ConsultaUsuarios consultas;
    private final CadastroPendente pendencias;

    Contas(Usuarios usuarios, ConsultaUsuarios consultas, CadastroPendente pendencias) {
        this.usuarios = usuarios;
        this.consultas = consultas;
        this.pendencias = pendencias;
    }

    public static String normalizarEmail(String email) { return email.strip().toLowerCase(Locale.ROOT); }

    public void disponibilidade(DisponibilidadeConta dados) {
        if ((dados.email() == null) == (dados.cpf() == null)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        boolean existente;
        if (dados.email() != null) {
            if (dados.email().isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            existente = consultas.emailExiste(normalizarEmail(dados.email()));
        } else {
            String cpf = ValidacaoPerfil.validarCpf(dados.cpf());
            existente = consultas.cpfExiste(cpf);
        }
        if (existente) throw new ResponseStatusException(HttpStatus.CONFLICT);
    }

    public String cadastrar(CadastroConta dados) {
        return tratarDuplicidade(() -> pendencias.criar(dados, ValidacaoPerfil.validar(dados.perfil())));
    }

    public void verificarEmail(String challenge, String codigo) {
        HttpStatus resultado = tratarDuplicidade(() -> pendencias.verificar(challenge, codigo));
        if (resultado != HttpStatus.NO_CONTENT) throw new ResponseStatusException(resultado);
    }

    public void reenviarCodigo(String challenge) {
        pendencias.reenviar(challenge);
    }

    public void completarPerfil(String email, DadosPerfil dados) {
        if (tratarDuplicidade(() -> usuarios.completarPerfil(email, ValidacaoPerfil.validar(dados))) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Perfil já preenchido.");
        }
    }

    public PerfilConta sessao(String email) {
        return usuarios.findByEmail(email).map(u -> new PerfilConta(u.username(), u.email(), u.perfilCompleto()))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private static <T> T tratarDuplicidade(Supplier<T> operacao) {
        try {
            return operacao.get();
        } catch (DataAccessException ex) {
            if (ex.getMostSpecificCause() instanceof SQLiteException sqlite
                    && sqlite.getResultCode() == SQLiteErrorCode.SQLITE_CONSTRAINT_UNIQUE) {
                throw new RegistroDuplicado(ex);
            }
            throw ex;
        }
    }

    public static final class RegistroDuplicado extends RuntimeException {
        private RegistroDuplicado(DataAccessException causa) { super(causa); }
    }
}
