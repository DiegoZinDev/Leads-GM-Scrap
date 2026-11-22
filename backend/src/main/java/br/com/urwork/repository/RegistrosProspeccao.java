package br.com.urwork.repository;

import br.com.urwork.dto.EstadoProspeccao;
import br.com.urwork.dto.Filtros;
import br.com.urwork.dto.ResultadoProspeccao;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;

@Repository
public class RegistrosProspeccao {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final TransactionTemplate tx;

    RegistrosProspeccao(JdbcTemplate db, ObjectMapper json, TransactionTemplate tx) {
        this.db = db;
        this.json = json;
        this.tx = tx;
    }

    private static final String CONSULTA = """
        SELECT p.*,v.criterios,fs.instagram,fs.whatsapp,fs.seguidores,rpdf.titulo AS titulo_pdf,COALESCE(rpdf.estado,'SEM_PDF') AS estado_pdf, (SELECT COUNT(*) FROM resultado_prospeccao r WHERE r.execucao=p.id) AS total
        FROM prospeccao p JOIN usuario u ON u.id_usuario=p.dono LEFT JOIN relatorio rpdf ON rpdf.execucao=p.id LEFT JOIN busca_vaga v ON v.execucao=p.id LEFT JOIN filtro_social fs ON fs.execucao=p.id WHERE u.email=?
        """;
    private EstadoProspeccao mapear(java.sql.ResultSet rs, int n) throws SQLException {
        String criterios = rs.getString("criterios");
        return new EstadoProspeccao(rs.getLong("id"),rs.getString("nicho"),
        rs.getString("regiao"),rs.getInt("meta"),rs.getInt("total"),rs.getString("estado"),rs.getString("criada_em"),
        rs.getString("titulo_pdf"),rs.getString("estado_pdf"),new Filtros(rs.getBoolean("instagram"),rs.getBoolean("whatsapp"),(Integer)rs.getObject("seguidores")),criterios == null ? "LEADS" : "VAGAS",criterios == null ? null : lerJson(criterios));
    }
    private JsonNode lerJson(String dados) throws SQLException {
        try { return json.readTree(dados); } catch (java.io.IOException ex) { throw new SQLException(ex); }
    }

    public void iniciar() {
        new ResourceDatabasePopulator(new ClassPathResource("prospeccoes.sql")).execute(db.getDataSource());
        tx.executeWithoutResult(s -> {
            db.update("UPDATE relatorio SET estado='FALHOU' WHERE estado='PENDENTE'");
            db.update("UPDATE prospeccao SET estado='INTERROMPIDA' WHERE estado='EM_ANDAMENTO'");
        });
    }

    public List<EstadoProspeccao> historico(String email) {
        return db.query(CONSULTA + " ORDER BY p.id DESC", this::mapear, email);
    }

    public Optional<EstadoProspeccao> consultar(String email, long id) {
        return db.query(CONSULTA + " AND p.id=?", this::mapear, email,id).stream().findFirst();
    }

    public List<EstadoProspeccao> consultarPorChave(String email, String chave) {
        return db.query(CONSULTA + " AND p.chave=?", this::mapear,email,chave);
    }

    public OptionalLong registrar(long dono, String chave, String nicho, String regiao, int meta,
                                  Filtros filtros, JsonNode criterios, String tituloPdf) {
        return tx.execute(status -> {
            var inseridos = db.queryForList("""
                INSERT INTO prospeccao(dono,chave,nicho,regiao,meta,estado,criada_em)
                VALUES(?,?,?,?,?,'EM_ANDAMENTO',?) ON CONFLICT DO NOTHING RETURNING id
                """, Long.class, dono,chave,nicho,regiao,meta,Instant.now().toString());
            if (inseridos.isEmpty()) {
                status.setRollbackOnly();
                return OptionalLong.empty();
            }
            long nova = inseridos.getFirst();
            if (!filtros.equals(Filtros.NENHUM)) db.update("INSERT INTO filtro_social VALUES(?,?,?,?)",nova,filtros.instagramVerificado(),filtros.whatsappLinkPublicado(),filtros.seguidoresMinimos());
            if (criterios != null) db.update("INSERT INTO busca_vaga(execucao,criterios) VALUES(?,?)",nova,criterios.toString());
            if (tituloPdf != null) db.update("INSERT INTO relatorio(execucao,titulo) VALUES(?,?)", nova,tituloPdf);
            return OptionalLong.of(nova);
        });
    }

    public void salvarResultado(long id, int ordem, String identidade, JsonNode lead) {
        db.update("INSERT INTO resultado_prospeccao(execucao,ordem,identidade,coletado_em,dados) VALUES(?,?,?,?,?)",
            id,ordem,identidade,Instant.now().toString(),lead.toString());
    }

    public List<ResultadoProspeccao> resultados(String email, Long id, boolean vagas) {
        var filtro = id == null ? "" : " AND p.id=?";
        var args = id == null ? new Object[]{email} : new Object[]{email,id};
        return db.query("""
            SELECT * FROM (
                SELECT r.*, ROW_NUMBER() OVER(PARTITION BY identidade ORDER BY execucao DESC,ordem DESC) AS pos
                FROM resultado_prospeccao r JOIN prospeccao p ON p.id=r.execucao
                JOIN usuario u ON u.id_usuario=p.dono WHERE u.email=?
            """ + (vagas ? " AND EXISTS " : " AND NOT EXISTS ") + "(SELECT 1 FROM busca_vaga v WHERE v.execucao=p.id)" + filtro + ") WHERE pos=1 ORDER BY execucao DESC,ordem", (rs,n) -> {
                try { return new ResultadoProspeccao(rs.getLong("execucao"),rs.getString("coletado_em"),json.readTree(rs.getString("dados"))); }
                catch (java.io.IOException ex) { throw new SQLException("Resultado inválido",ex); }
            }, args);
    }
}
