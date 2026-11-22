package br.com.urwork.controller;

import br.com.urwork.dto.AutorizacaoConexao;
import br.com.urwork.dto.EstadoConexao;
import br.com.urwork.dto.RedeSocial;
import br.com.urwork.service.Conexoes;
import jakarta.servlet.http.HttpSession;
import java.net.URI;
import java.security.Principal;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/conexoes")
class ConexaoController {
    private final Conexoes conexoes;

    ConexaoController(Conexoes conexoes) { this.conexoes = conexoes; }

    @GetMapping
    List<EstadoConexao> listar(Principal usuario) {
        return conexoes.listar(usuario.getName());
    }

    @PostMapping("/{rede}/autorizar")
    AutorizacaoConexao autorizar(Principal usuario, @PathVariable RedeSocial rede, HttpSession sessao) {
        return new AutorizacaoConexao(conexoes.autorizar(usuario.getName(),rede,sessao));
    }

    @GetMapping("/retorno")
    ResponseEntity<Void> retorno(Principal usuario, HttpSession sessao, @RequestParam String state,
                                 @RequestParam(required=false) String code) {
        conexoes.retorno(usuario.getName(),sessao,state,code);
        return ResponseEntity.status(SEE_OTHER).location(URI.create("/#nova-prospeccao"))
            .header("Referrer-Policy","no-referrer").build();
    }

    @DeleteMapping("/{rede}") @ResponseStatus(NO_CONTENT)
    void remover(Principal usuario, @PathVariable RedeSocial rede) {
        conexoes.remover(usuario.getName(),rede);
    }
}
