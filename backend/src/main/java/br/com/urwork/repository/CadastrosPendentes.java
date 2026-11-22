package br.com.urwork.repository;

import br.com.urwork.entity.EstadoCadastroPendente;
import br.com.urwork.entity.PerfilUsuario;
import br.com.urwork.entity.Usuario;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class CadastrosPendentes {
    private final JdbcTemplate db;

    CadastrosPendentes(JdbcTemplate db) { this.db = db; }

    public int inserir(String challenge, String endereco, String username, String senha, PerfilUsuario perfil,
                       String hash, Instant agora, Instant expiraEm) {
        db.update("DELETE FROM cadastro_pendente WHERE expira_em <= ?", agora.toString());
        return db.update("""
                INSERT INTO cadastro_pendente (challenge, email, username, senha, cpf, finalidade,
                    empresa, ramo, servico, localidade, cargo, modalidade, codigo_hash, expira_em, ultimo_envio)
                SELECT ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?
                WHERE NOT EXISTS (SELECT 1 FROM usuario WHERE email = ? OR cpf = ?)
                """, challenge, endereco, username, senha, perfil.cpf(), perfil.finalidade(),
                perfil.empresa(), perfil.ramo(), perfil.servico(), perfil.localidade(), perfil.cargo(),
                perfil.modalidade(), hash, expiraEm.toString(), agora.toString(),
                endereco, perfil.cpf());
    }

    public void cancelarEnvio(String challenge, String hash) {
        db.update("DELETE FROM cadastro_pendente WHERE challenge = ? AND codigo_hash = ?", challenge, hash);
    }

    public void registrarTentativa(String challenge) {
        db.update("UPDATE cadastro_pendente SET tentativas = tentativas + 1 WHERE challenge = ?", challenge);
    }

    public List<Usuario> retirar(String challenge) {
        return db.query("""
                DELETE FROM cadastro_pendente WHERE challenge = ?
                RETURNING username, email, senha, cpf, finalidade, empresa, ramo, servico, localidade, cargo, modalidade
                """, (row, i) -> new Usuario(row.getString("username"), row.getString("email"), row.getString("senha"),
                new PerfilUsuario(row.getString("cpf"), row.getString("finalidade"), row.getString("empresa"),
                        row.getString("ramo"), row.getString("servico"), row.getString("localidade"),
                        row.getString("cargo"), row.getString("modalidade"))), challenge);
    }

    public void restaurarCodigo(String challenge, EstadoCadastroPendente anterior, String hashAtual) {
        db.update("""
                UPDATE cadastro_pendente SET codigo_hash = ?, expira_em = ?, ultimo_envio = ?, reenvios = ?
                WHERE challenge = ? AND codigo_hash = ?
                """, anterior.hash(), anterior.expiraEm().toString(), anterior.ultimoEnvio().toString(),
                anterior.reenvios(), challenge, hashAtual);
    }

    public void reservarCodigo(String challenge, String hash, Instant agora, Instant expiraEm) {
        db.update("""
                UPDATE cadastro_pendente SET codigo_hash = ?, expira_em = ?, ultimo_envio = ?, reenvios = reenvios + 1
                WHERE challenge = ?
                """, hash, expiraEm.toString(), agora.toString(), challenge);
    }

    public EstadoCadastroPendente estado(String challenge) {
        return db.query("""
                SELECT email, codigo_hash, expira_em, tentativas, ultimo_envio, reenvios
                FROM cadastro_pendente WHERE challenge = ?
                """, (rs, i) -> new EstadoCadastroPendente(rs.getString("email"), rs.getString("codigo_hash"),
                Instant.parse(rs.getString("expira_em")), rs.getInt("tentativas"),
                Instant.parse(rs.getString("ultimo_envio")), rs.getInt("reenvios")), challenge).stream()
                .findFirst().orElse(null);
    }
}
