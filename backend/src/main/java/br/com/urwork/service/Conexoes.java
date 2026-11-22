package br.com.urwork.service;

import br.com.urwork.dto.EstadoConexao;
import br.com.urwork.dto.EstadoConexao.Filtro;
import br.com.urwork.dto.Filtros;
import br.com.urwork.dto.RedeSocial;
import br.com.urwork.repository.ConexoesSociais;
import jakarta.servlet.http.HttpSession;
import java.net.URI;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.security.crypto.encrypt.Encryptors;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
public class Conexoes {
    private record Tentativa(String dono, RedeSocial rede, String state, Instant expira) {}
    private final ConexoesSociais registros;
    private final Meta meta;
    Conexoes(ConexoesSociais registros, Meta meta) { this.registros = registros; this.meta = meta; }

    public List<EstadoConexao> listar(String email) {
        return Arrays.stream(RedeSocial.values()).map(r -> consultar(email,r)).toList();
    }
    private EstadoConexao consultar(String email, RedeSocial rede) {
        if (!meta.configurada(rede)) return new EstadoConexao(rede,"NAO_CONFIGURADA",List.of());
        var salvo = registros.tokens(email,rede);
        if (salvo.isEmpty()) return new EstadoConexao(rede,"DESCONECTADA",List.of());
        try {
            if (meta.valida(rede,cifra().decrypt(salvo.getFirst())))
                return new EstadoConexao(rede,"CONECTADA",rede == RedeSocial.INSTAGRAM ? List.of(Filtro.INSTAGRAM_VERIFICADO,Filtro.SEGUIDORES_MINIMOS) : List.of(Filtro.WHATSAPP_LINK_PUBLICADO));
            return new EstadoConexao(rede,"EXPIRADA",List.of());
        } catch (ResponseStatusException | IllegalStateException ex) { return new EstadoConexao(rede,"INDISPONIVEL",List.of()); }
    }
    void exigir(String email, Filtros filtros) {
        if (filtros.instagramVerificado() || filtros.seguidoresMinimos() != null)
            exigirConectada(email,RedeSocial.INSTAGRAM);
        if (filtros.whatsappLinkPublicado())
            exigirConectada(email,RedeSocial.WHATSAPP);
    }
    static final class FalhaSocial extends ResponseStatusException {
        private final org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        FalhaSocial(String motivo) {
            super(motivo.equals("INDISPONIVEL") ? SERVICE_UNAVAILABLE : CONFLICT);
            headers.set("UrWork-Conexao-Social",motivo);
        }
        @Override public org.springframework.http.HttpHeaders getHeaders() { return headers; }
    }
    private void exigirConectada(String email, RedeSocial rede) {
        var estado = consultar(email,rede);
        if (!estado.estado().equals("CONECTADA"))
            throw new FalhaSocial(estado.estado());
    }
    private org.springframework.security.crypto.encrypt.TextEncryptor cifra() {
        return Encryptors.delux(meta.valor("CHAVE"),"5572576f726b4d657461");
    }
    public URI autorizar(String email, RedeSocial rede, HttpSession sessao) {
        if (!meta.configurada(rede)) throw new ResponseStatusException(SERVICE_UNAVAILABLE);
        String state = UUID.randomUUID().toString();
        sessao.setAttribute("meta.oauth",new Tentativa(email,rede,state,Instant.now().plusSeconds(600)));
        return meta.autorizar(rede,state);
    }
    public void retorno(String email, HttpSession sessao, String state, String code) {
        Tentativa t;
        synchronized (sessao) {
            t = (Tentativa)sessao.getAttribute("meta.oauth");
            if (t == null || !t.dono.equals(email) || !t.state.equals(state) || !Instant.now().isBefore(t.expira))
                throw new ResponseStatusException(BAD_REQUEST);
            sessao.removeAttribute("meta.oauth");
        }
        if (code != null && !code.isBlank()) {
            String token = meta.trocar(code);
            if (!meta.valida(t.rede,token)) throw new ResponseStatusException(FORBIDDEN);
            registros.salvar(t.dono,t.rede,cifra().encrypt(token));
        }
    }

    public void remover(String email, RedeSocial rede) {
        registros.remover(email,rede);
    }
}
