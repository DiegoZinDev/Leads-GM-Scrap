package br.com.urwork.controller;

import br.com.urwork.dto.CadastroConta;
import br.com.urwork.dto.PerfilConta;
import br.com.urwork.dto.ProtecaoCsrf;
import br.com.urwork.dto.DisponibilidadeConta;
import br.com.urwork.dto.ChallengeCadastro;
import br.com.urwork.dto.VerificacaoEmail;
import br.com.urwork.dto.DadosPerfil;
import br.com.urwork.service.Contas;
import java.security.Principal;
import jakarta.validation.Valid;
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

    @PostMapping("/disponibilidade")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void disponibilidade(@Valid @RequestBody DisponibilidadeConta dados) {
        contas.disponibilidade(dados);
    }

    @PostMapping("/cadastro")
    @ResponseStatus(HttpStatus.CREATED)
    ChallengeCadastro cadastrar(@Valid @RequestBody CadastroConta dados) {
        return new ChallengeCadastro(contas.cadastrar(dados));
    }

    @PostMapping("/verificar-email")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void verificarEmail(@Valid @RequestBody VerificacaoEmail dados) {
        contas.verificarEmail(dados.challenge(), dados.codigo());
    }

    @PostMapping("/reenviar-codigo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reenviarCodigo(@Valid @RequestBody ChallengeCadastro dados) {
        contas.reenviarCodigo(dados.challenge());
    }

    @PostMapping("/perfil")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void completarPerfil(Principal principal, @Valid @RequestBody DadosPerfil dados) {
        contas.completarPerfil(principal.getName(), dados);
    }

    @ExceptionHandler(Contas.RegistroDuplicado.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    void conflito() {}

    // Erros padrão de validação podem registrar o valor rejeitado, inclusive senha e CPF.
    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    void entradaInvalida() {}

    @GetMapping("/sessao")
    PerfilConta sessao(Principal principal) {
        return contas.sessao(principal.getName());
    }
}
