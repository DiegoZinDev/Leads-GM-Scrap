package br.com.urwork.repository;

import br.com.urwork.dto.RedeSocial;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ConexoesSociais {
    private final JdbcTemplate db;

    ConexoesSociais(JdbcTemplate db) { this.db = db; }

    public List<String> tokens(String email, RedeSocial rede) {
        return db.queryForList("SELECT token FROM conexao_social WHERE dono=(SELECT id_usuario FROM usuario WHERE email=?) AND rede=?",String.class,email,rede.name());
    }

    public void salvar(String email, RedeSocial rede, String token) {
        db.update("""
            INSERT INTO conexao_social(dono,rede,token) SELECT id_usuario,?,? FROM usuario WHERE email=?
            ON CONFLICT(dono,rede) DO UPDATE SET token=excluded.token
            """,rede.name(),token,email);
    }

    public void remover(String email, RedeSocial rede) {
        db.update("DELETE FROM conexao_social WHERE dono=(SELECT id_usuario FROM usuario WHERE email=?) AND rede=?",email,rede.name());
    }
}
