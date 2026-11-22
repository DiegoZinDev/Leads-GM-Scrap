package br.com.urwork.service;

import br.com.urwork.dto.CadastroConta;
import br.com.urwork.entity.EstadoCadastroPendente;
import br.com.urwork.entity.PerfilUsuario;
import br.com.urwork.repository.CadastrosPendentes;
import br.com.urwork.repository.Usuarios;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
class CadastroPendente {
    private static final int LIMITE = 5;
    private static final int VALIDADE_SEGUNDOS = 600;
    private static final int INTERVALO_REENVIO_SEGUNDOS = 60;
    private final SecureRandom random = new SecureRandom();
    private final CadastrosPendentes cadastros;
    private final Usuarios usuarios;
    private final PasswordEncoder encoder;
    private final EmailVerificacao email;
    private final TransactionTemplate transacao;

    CadastroPendente(CadastrosPendentes cadastros, Usuarios usuarios, PasswordEncoder encoder,
                     EmailVerificacao email, PlatformTransactionManager transacoes) {
        this.cadastros = cadastros;
        this.usuarios = usuarios;
        this.encoder = encoder;
        this.email = email;
        this.transacao = new TransactionTemplate(transacoes);
    }

    String criar(CadastroConta dados, PerfilUsuario perfil) {
        String challenge = UUID.randomUUID().toString();
        String endereco = Contas.normalizarEmail(dados.email());
        String codigo = gerarCodigo();
        String senha = encoder.encode(dados.password());
        String hash = encoder.encode(codigo);
        Instant agora = agora();
        int inseridos = cadastros.inserir(challenge, endereco, dados.username().strip(), senha, perfil, hash,
                agora, agora.plusSeconds(VALIDADE_SEGUNDOS));
        if (inseridos == 0) throw new ResponseStatusException(HttpStatus.CONFLICT);

        try {
            email.enviar(endereco, codigo);
        } catch (ResponseStatusException ex) {
            cadastros.cancelarEnvio(challenge, hash);
            throw ex;
        }
        return challenge;
    }

    @Transactional
    HttpStatus verificar(String challenge, String codigo) {
        EstadoCadastroPendente estado = cadastros.estado(challenge);
        if (estado == null || !estado.expiraEm().isAfter(agora())) return HttpStatus.NOT_FOUND;
        if (estado.tentativas() >= LIMITE) return HttpStatus.LOCKED;
        if (!encoder.matches(codigo, estado.hash())) {
            cadastros.registrarTentativa(challenge);
            return estado.tentativas() + 1 >= LIMITE ? HttpStatus.LOCKED : HttpStatus.BAD_REQUEST;
        }

        var contas = cadastros.retirar(challenge);
        if (contas.isEmpty()) return HttpStatus.NOT_FOUND;
        usuarios.saveAndFlush(contas.getFirst());
        return HttpStatus.NO_CONTENT;
    }

    void reenviar(String challenge) {
        Reenvio reenvio = transacao.execute(status -> reservarReenvio(challenge));
        EstadoCadastroPendente anterior = reenvio.anterior();
        try {
            email.enviar(anterior.email(), reenvio.codigo());
        } catch (ResponseStatusException ex) {
            // Restaura o código anterior sem desfazer tentativas registradas durante o envio.
            cadastros.restaurarCodigo(challenge, anterior, reenvio.hash());
            throw ex;
        }
    }

    private Reenvio reservarReenvio(String challenge) {
        EstadoCadastroPendente estado = cadastros.estado(challenge);
        Instant agora = agora();
        if (estado == null || !estado.expiraEm().isAfter(agora)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (estado.tentativas() >= LIMITE || estado.reenvios() >= LIMITE) {
            throw new ResponseStatusException(HttpStatus.LOCKED);
        }
        if (estado.ultimoEnvio().plusSeconds(INTERVALO_REENVIO_SEGUNDOS).isAfter(agora)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        }
        String codigo;
        do {
            codigo = gerarCodigo();
        } while (encoder.matches(codigo, estado.hash()));
        String hash = encoder.encode(codigo);
        cadastros.reservarCodigo(challenge, hash, agora, agora.plusSeconds(VALIDADE_SEGUNDOS));
        return new Reenvio(estado, codigo, hash);
    }

    private String gerarCodigo() {
        return String.format(Locale.ROOT, "%04d", random.nextInt(10_000));
    }

    private static Instant agora() { return Instant.now().truncatedTo(ChronoUnit.SECONDS); }

    private record Reenvio(EstadoCadastroPendente anterior, String codigo, String hash) {}
}
