package br.com.urwork.repository;

import br.com.urwork.dto.ItemRelatorio;
import br.com.urwork.entity.ArquivoRelatorio;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;

@Repository
public class RegistrosRelatorio {
    private static final String DONO = """
        FROM relatorio r JOIN prospeccao p ON p.id=r.execucao JOIN usuario u ON u.id_usuario=p.dono
        WHERE r.estado='DISPONIVEL' AND u.email=?
        """;
    private final JdbcTemplate db;
    private final TransactionTemplate tx;

    RegistrosRelatorio(JdbcTemplate db, TransactionTemplate tx) {
        this.db = db;
        this.tx = tx;
    }

    public List<ItemRelatorio> listar(String email, LocalDate semana) {
        return db.query("SELECT r.id,r.execucao,r.titulo,r.gerado_em,r.semana,r.nome_arquivo " + DONO
            + (semana==null ? "" : " AND r.semana=?") + " ORDER BY r.gerado_em DESC,r.id DESC",
            (rs,i)->new ItemRelatorio(rs.getLong(1),rs.getLong(2),rs.getString(3),rs.getString(4),rs.getString(5),rs.getString(6)),
            semana==null ? new Object[]{email} : new Object[]{email,semana.toString()});
    }

    public Optional<ArquivoRelatorio> baixar(String email, long id) {
        return db.query("SELECT r.nome_arquivo,r.pdf " + DONO + " AND r.id=?",
            (rs,i)->new ArquivoRelatorio(rs.getString(1),rs.getBytes(2)),email,id).stream().findFirst();
    }

    public List<Map<String,Object>> pedidosPendentes(long execucao) {
        return db.queryForList("""
            SELECT EXISTS(SELECT 1 FROM busca_vaga v WHERE v.execucao=p.id) AS vagas,r.id,r.titulo,p.meta,p.nicho,p.regiao,p.criada_em FROM relatorio r JOIN prospeccao p
            ON p.id=r.execucao WHERE r.execucao=? AND r.estado='PENDENTE'
            """,execucao);
    }

    public List<String> resultadosOrdenados(long execucao) {
        return db.queryForList("SELECT dados FROM resultado_prospeccao WHERE execucao=? ORDER BY ordem",String.class,execucao);
    }

    public void disponibilizar(long execucao, String estado, long id, String geradoEm, String semana, String nome, byte[] pdf) {
        tx.executeWithoutResult(s->{
            db.update("UPDATE relatorio SET estado='DISPONIVEL',gerado_em=?,semana=?,nome_arquivo=?,pdf=? WHERE id=?",
                geradoEm,semana,nome,pdf,id);
            encerrar(execucao,estado);
        });
    }

    public void finalizarSemPdf(long execucao, String estado) {
        tx.executeWithoutResult(s->{
            db.update("UPDATE relatorio SET estado='FALHOU' WHERE execucao=? AND estado='PENDENTE'",execucao);
            encerrar(execucao,estado);
        });
    }

    private void encerrar(long execucao,String estado) {
        db.update("UPDATE prospeccao SET estado=? WHERE id=? AND estado='EM_ANDAMENTO'",estado,execucao);
    }
}
