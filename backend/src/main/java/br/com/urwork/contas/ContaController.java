package br.com.urwork.contas;

import java.security.Principal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.sqlite.SQLiteException;
import org.sqlite.SQLiteErrorCode;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
class ContaController {
    private static final String CHALLENGE = "[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}";
    private final Usuarios usuarios;
    private final CadastroPendente pendencias;
    private final JdbcTemplate db;
    ContaController(Usuarios usuarios, CadastroPendente pendencias, JdbcTemplate db) {
        this.usuarios = usuarios;
        this.pendencias = pendencias;
        this.db = db;
    }

    record Cadastro(@NotBlank @Size(max=80) String username, @NotBlank @Email @Size(max=254) String email,
                    @NotBlank @Size(max=8) @Pattern(regexp="(?=.*\\p{Lu})(?=.*[\\p{P}\\p{S}])(?=(?:[^0-9]*[0-9]){2}).*") String password, @Valid @NotNull DadosPerfil perfil) {}
    record Perfil(String username, String email, boolean perfilCompleto) {}
    record Protecao(String headerName, String token) {}
    record Disponibilidade(@Email @Size(max=254) String email, String cpf) {}
    record Challenge(@NotNull @Pattern(regexp=CHALLENGE) String challenge) {}
    record Verificacao(@NotNull @Pattern(regexp=CHALLENGE) String challenge,
                       @NotNull @Pattern(regexp="[0-9]{4}") String codigo) {}

    @GetMapping("/csrf")
    Protecao csrf(CsrfToken csrf) { return new Protecao(csrf.getHeaderName(), csrf.getToken()); }

    @PostMapping("/disponibilidade")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void disponibilidade(@Valid @RequestBody Disponibilidade dados) {
        if ((dados.email() == null) == (dados.cpf() == null)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        boolean existente;
        if (dados.email() != null) {
            if (dados.email().isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            existente = db.queryForObject("SELECT EXISTS(SELECT 1 FROM usuario WHERE email = ? LIMIT 1)",
                    Boolean.class, Seguranca.normalizarEmail(dados.email()));
        } else {
            String cpf = DadosPerfil.validarCpf(dados.cpf());
            existente = db.queryForObject("SELECT EXISTS(SELECT 1 FROM usuario WHERE cpf = ? LIMIT 1)", Boolean.class, cpf);
        }
        if (existente) throw new ResponseStatusException(HttpStatus.CONFLICT);
    }

    @PostMapping("/cadastro")
    @ResponseStatus(HttpStatus.CREATED)
    Challenge cadastrar(@Valid @RequestBody Cadastro dados) {
        return new Challenge(pendencias.criar(dados, dados.perfil().validado()));
    }

    @PostMapping("/verificar-email")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void verificarEmail(@Valid @RequestBody Verificacao dados) {
        HttpStatus resultado = pendencias.verificar(dados.challenge(), dados.codigo());
        if (resultado != HttpStatus.NO_CONTENT) throw new ResponseStatusException(resultado);
    }

    @PostMapping("/reenviar-codigo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reenviarCodigo(@Valid @RequestBody Challenge dados) {
        pendencias.reenviar(dados.challenge());
    }

    @PostMapping("/perfil")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void completarPerfil(Principal principal, @Valid @RequestBody DadosPerfil dados) {
        if (usuarios.completarPerfil(principal.getName(), dados.validado()) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Perfil já preenchido.");
        }
    }

    @ExceptionHandler(DataAccessException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    void conflito(DataAccessException ex) {
        if (!(ex.getMostSpecificCause() instanceof SQLiteException sqlite)
                || sqlite.getResultCode() != SQLiteErrorCode.SQLITE_CONSTRAINT_UNIQUE) throw ex;
    }

    // Erros padrão de validação podem registrar o valor rejeitado, inclusive senha e CPF.
    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    void entradaInvalida() {}

    @GetMapping("/sessao")
    Perfil sessao(Principal principal) {
        return usuarios.findByEmail(principal.getName()).map(u -> new Perfil(u.username(), u.email(), u.perfilCompleto()))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }
}
