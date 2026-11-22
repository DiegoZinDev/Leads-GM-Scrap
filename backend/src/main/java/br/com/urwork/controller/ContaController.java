package br.com.urwork.controller;

import br.com.urwork.dto.CadastroConta;
import br.com.urwork.dto.DadosPerfil;
import br.com.urwork.dto.PerfilConta;
import br.com.urwork.dto.ProtecaoCsrf;
import br.com.urwork.service.Contas;

import java.security.Principal;
import jakarta.validation.Valid;
import org.springframework.dao.DataAccessException;
import org.sqlite.SQLiteException;
import org.sqlite.SQLiteErrorCode;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
class ContaController {
    private final Contas contas;

    ContaController(Contas contas) { this.contas = contas; }

    @GetMapping("/csrf")
    ProtecaoCsrf csrf(CsrfToken csrf) { return new ProtecaoCsrf(csrf.getHeaderName(), csrf.getToken()); }

    @PostMapping("/cadastro")
    @ResponseStatus(HttpStatus.CREATED)
    void cadastrar(@Valid @RequestBody CadastroConta dados) {
        contas.cadastrar(dados);
    }

    @PostMapping("/perfil")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void completarPerfil(Principal principal, @Valid @RequestBody DadosPerfil dados) {
        contas.completarPerfil(principal.getName(), dados);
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
    PerfilConta sessao(Principal principal) {
        return contas.sessao(principal.getName());
    }
}
