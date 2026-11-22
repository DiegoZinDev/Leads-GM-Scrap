package br.com.urwork.service;

import br.com.urwork.dto.ItemRelatorio;
import br.com.urwork.entity.ArquivoRelatorio;
import br.com.urwork.repository.RegistrosRelatorio;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Files;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
public class Relatorios {
    static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm").withZone(FUSO);
    private static final DateTimeFormatter NOME = DateTimeFormatter.ofPattern("uuuu-MM-dd - HH'h'mm").withZone(FUSO);
    private final RegistrosRelatorio registros;
    private final ObjectMapper json;

    Relatorios(RegistrosRelatorio registros, ObjectMapper json) {
        this.registros = registros;
        this.json = json;
    }

    static String tituloValido(String titulo) {
        if (titulo == null) return null;
        if (titulo.isBlank() || titulo.length()>100 || titulo.matches("(?s).*[\\p{Cntrl}<>:\"/\\\\|?*].*"))
            throw new ResponseStatusException(BAD_REQUEST);
        return titulo.strip();
    }

    static LocalDate semana(Instant gerado) {
        return gerado.atZone(FUSO).toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    public List<ItemRelatorio> listar(String email,LocalDate semana) {
        if (semana != null && semana.getDayOfWeek()!=DayOfWeek.MONDAY) throw new ResponseStatusException(BAD_REQUEST);
        return registros.listar(email,semana);
    }

    public ArquivoRelatorio baixar(String email,long id) {
        return registros.baixar(email,id).orElseThrow(()->new ResponseStatusException(NOT_FOUND));
    }

    void finalizar(long execucao,String estado) {
        if ("CONCLUIDA".equals(estado)) {
            var pedidos=registros.pedidosPendentes(execucao);
            if (!pedidos.isEmpty()) {
                try {
                    var pedido=pedidos.getFirst();
                    long id=((Number)pedido.get("id")).longValue();
                    var gerado=Instant.now();
                    String titulo=(String)pedido.get("titulo");
                    ObjectNode doc=json.valueToTree(pedido);
                    doc.put("execucao",execucao).put("inicio",HORA.format(Instant.parse((String)pedido.get("criada_em"))))
                        .put("geracao",HORA.format(gerado));
                    var leads=doc.putArray("leads");
                    for (String registro:registros.resultadosOrdenados(execucao))
                        leads.add(json.readTree(registro));
                    byte[] pdf=renderizar(doc);
                    String nome=titulo+" - "+NOME.format(gerado)+" - "+id+".pdf";
                    registros.disponibilizar(execucao,estado,id,gerado.toString(),semana(gerado).toString(),nome,pdf);
                    return;
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (IOException | RuntimeException ex) {
                    org.slf4j.LoggerFactory.getLogger(Relatorios.class).warn("Falha ao gerar PDF da execução {} ({})",execucao,ex.getClass().getSimpleName());
                }
            }
        }
        registros.finalizarSemPdf(execucao,estado);
    }

    byte[] renderizar(JsonNode lote) throws IOException,InterruptedException {
        var raiz=MotorPython.raizProjeto();
        var entrada=Files.createTempFile("urwork-lote-", ".json");
        try {
            json.writeValue(entrada.toFile(),lote);
            var saida=Files.createTempFile("urwork-relatorio-", ".pdf");
            try {
                var builder=new ProcessBuilder(MotorPython.interpretador(raiz),"-m","engine.relatorio")
                    .directory(raiz.toFile()).redirectInput(entrada.toFile()).redirectOutput(saida.toFile())
                    .redirectError(ProcessBuilder.Redirect.DISCARD);
                MotorPython.removerCredenciaisMeta(builder);
                builder.environment().put("PYTHONIOENCODING","utf-8");
                var processo=builder.start();
                try {
                    if (!processo.waitFor(2,java.util.concurrent.TimeUnit.MINUTES) || processo.exitValue()!=0)
                        throw new IOException("Renderização interrompida");
                    byte[] pdf = Files.readAllBytes(saida);
                    if (pdf.length < 5 || !new String(pdf,0,5,java.nio.charset.StandardCharsets.US_ASCII).equals("%PDF-"))
                        throw new IOException("O renderizador devolveu um arquivo inválido");
                    return pdf;
                } finally {
                    if (processo.isAlive()) {
                        var filhos=processo.descendants().toList();
                        processo.destroyForcibly();
                        filhos.forEach(ProcessHandle::destroyForcibly);
                        processo.waitFor();
                    }
                }
            } finally { Files.deleteIfExists(saida); }
        } finally { Files.deleteIfExists(entrada); }
    }
}
