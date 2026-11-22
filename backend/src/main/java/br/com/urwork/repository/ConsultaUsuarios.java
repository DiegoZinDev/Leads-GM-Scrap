package br.com.urwork.repository;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ConsultaUsuarios {
    private final JdbcTemplate db;

    ConsultaUsuarios(JdbcTemplate db) { this.db = db; }

    public List<Long> idsComPerfil(String email) {
        return db.queryForList("SELECT id_usuario FROM usuario WHERE email=? AND cpf IS NOT NULL", Long.class,email);
    }
}
