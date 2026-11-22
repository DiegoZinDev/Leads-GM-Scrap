package br.com.urwork.repository;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ConsultaUsuarios {
    private final JdbcTemplate db;

    ConsultaUsuarios(JdbcTemplate db) { this.db = db; }

    public boolean emailExiste(String email) {
        return db.queryForObject("SELECT EXISTS(SELECT 1 FROM usuario WHERE email = ? LIMIT 1)",
                Boolean.class, email);
    }

    public boolean cpfExiste(String cpf) {
        return db.queryForObject("SELECT EXISTS(SELECT 1 FROM usuario WHERE cpf = ? LIMIT 1)", Boolean.class, cpf);
    }

    public List<Long> idsComPerfil(String email) {
        return db.queryForList("SELECT id_usuario FROM usuario WHERE email=? AND cpf IS NOT NULL", Long.class,email);
    }
}
