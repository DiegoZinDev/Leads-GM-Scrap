package br.com.urwork.contas;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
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
    private final JdbcTemplate db;
    private final Usuarios usuarios;
    private final PasswordEncoder encoder;
    private final EmailVerificacao email;
    private final TransactionTemplate transacao;

    CadastroPendente(JdbcTemplate db, Usuarios usuarios, PasswordEncoder encoder,
                     EmailVerificacao email, PlatformTransactionManager transacoes) {
        this.db = db;
        this.usuarios = usuarios;
        this.encoder = encoder;
        this.email = email;
        this.transacao = new TransactionTemplate(transacoes);
    }

    String criar(ContaController.Cadastro dados, DadosPerfil perfil) {
        String challenge = UUID.randomUUID().toString();
        String endereco = Seguranca.normalizarEmail(dados.email());
        String codigo = gerarCodigo();
        String senha = encoder.encode(dados.password());
        String hash = encoder.encode(codigo);
        Instant agora = agora();
        db.update("DELETE FROM cadastro_pendente WHERE expira_em <= ?", agora.toString());
        int inseridos = db.update("""
                INSERT INTO cadastro_pendente (challenge, email, username, senha, cpf, finalidade,
                    empresa, ramo, servico, localidade, cargo, modalidade, codigo_hash, expira_em, ultimo_envio)
                SELECT ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?
                WHERE NOT EXISTS (SELECT 1 FROM usuario WHERE email = ? OR cpf = ?)
                """, challenge, endereco, dados.username().strip(), senha, perfil.cpf(), perfil.finalidade(),
                perfil.empresa(), perfil.ramo(), perfil.servico(), perfil.localidade(), perfil.cargo(),
                perfil.modalidade(), hash, agora.plusSeconds(VALIDADE_SEGUNDOS).toString(), agora.toString(),
                endereco, perfil.cpf());
        if (inseridos == 0) throw new ResponseStatusException(HttpStatus.CONFLICT);

        try {
            email.enviar(endereco, codigo);
        } catch (ResponseStatusException ex) {
            db.update("DELETE FROM cadastro_pendente WHERE challenge = ? AND codigo_hash = ?", challenge, hash);
            throw ex;
        }
        return challenge;
    }

    @Transactional
    HttpStatus verificar(String challenge, String codigo) {
        Estado estado = estado(challenge);
        if (estado == null || !estado.expiraEm().isAfter(agora())) return HttpStatus.NOT_FOUND;
        if (estado.tentativas() >= LIMITE) return HttpStatus.LOCKED;
        if (!encoder.matches(codigo, estado.hash())) {
            db.update("UPDATE cadastro_pendente SET tentativas = tentativas + 1 WHERE challenge = ?", challenge);
            return estado.tentativas() + 1 >= LIMITE ? HttpStatus.LOCKED : HttpStatus.BAD_REQUEST;
        }

        var contas = db.query("""
                DELETE FROM cadastro_pendente WHERE challenge = ?
                RETURNING username, email, senha, cpf, finalidade, empresa, ramo, servico, localidade, cargo, modalidade
                """, (row, i) -> new Usuario(row.getString("username"), row.getString("email"), row.getString("senha"),
                new DadosPerfil(row.getString("cpf"), row.getString("finalidade"), row.getString("empresa"),
                        row.getString("ramo"), row.getString("servico"), row.getString("localidade"),
                        row.getString("cargo"), row.getString("modalidade"))), challenge);
        if (contas.isEmpty()) return HttpStatus.NOT_FOUND;
        usuarios.saveAndFlush(contas.getFirst());
        return HttpStatus.NO_CONTENT;
    }

    void reenviar(String challenge) {
        Reenvio reenvio = transacao.execute(status -> reservarReenvio(challenge));
        Estado anterior = reenvio.anterior();
        try {
            email.enviar(anterior.email(), reenvio.codigo());
        } catch (ResponseStatusException ex) {
            // Restaura o código anterior sem desfazer tentativas registradas durante o envio.
            db.update("""
                    UPDATE cadastro_pendente SET codigo_hash = ?, expira_em = ?, ultimo_envio = ?, reenvios = ?
                    WHERE challenge = ? AND codigo_hash = ?
                    """, anterior.hash(), anterior.expiraEm().toString(), anterior.ultimoEnvio().toString(),
                    anterior.reenvios(), challenge, reenvio.hash());
            throw ex;
        }
    }

    private Reenvio reservarReenvio(String challenge) {
        Estado estado = estado(challenge);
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
        db.update("""
                UPDATE cadastro_pendente SET codigo_hash = ?, expira_em = ?, ultimo_envio = ?, reenvios = reenvios + 1
                WHERE challenge = ?
                """, hash, agora.plusSeconds(VALIDADE_SEGUNDOS).toString(), agora.toString(), challenge);
        return new Reenvio(estado, codigo, hash);
    }

    private Estado estado(String challenge) {
        return db.query("""
                SELECT email, codigo_hash, expira_em, tentativas, ultimo_envio, reenvios
                FROM cadastro_pendente WHERE challenge = ?
                """, (rs, i) -> new Estado(rs.getString("email"), rs.getString("codigo_hash"),
                Instant.parse(rs.getString("expira_em")), rs.getInt("tentativas"),
                Instant.parse(rs.getString("ultimo_envio")), rs.getInt("reenvios")), challenge).stream()
                .findFirst().orElse(null);
    }

    private String gerarCodigo() {
        return String.format(Locale.ROOT, "%04d", random.nextInt(10_000));
    }

    private static Instant agora() { return Instant.now().truncatedTo(ChronoUnit.SECONDS); }

    private record Estado(String email, String hash, Instant expiraEm, int tentativas, Instant ultimoEnvio, int reenvios) {}
    private record Reenvio(Estado anterior, String codigo, String hash) {}
}
