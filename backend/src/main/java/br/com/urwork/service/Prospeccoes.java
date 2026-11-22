package br.com.urwork.service;

import br.com.urwork.dto.EntradaProspeccao;
import br.com.urwork.dto.EstadoProspeccao;
import br.com.urwork.dto.Filtros;
import br.com.urwork.dto.PedidoPython;
import br.com.urwork.dto.ResultadoProspeccao;
import br.com.urwork.repository.ConsultaUsuarios;
import br.com.urwork.repository.RegistrosProspeccao;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.context.annotation.DependsOn;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
@DependsOn("migracaoContas")
public class Prospeccoes {
    public record Inicio(EstadoProspeccao estado, boolean nova) {}

    private final RegistrosProspeccao registros;
    private final ConsultaUsuarios usuarios;
    private final MotorPython motor;
    private final Relatorios relatorios;
    private final Conexoes conexoes;
    private final ObjectMapper json;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(Thread.ofVirtual().factory());

    Prospeccoes(RegistrosProspeccao registros, ConsultaUsuarios usuarios, MotorPython motor, ObjectMapper json,
                Relatorios relatorios, Conexoes conexoes) {
        this.registros = registros;
        this.usuarios = usuarios;
        this.conexoes = conexoes;
        this.relatorios = relatorios;
        this.motor = motor;
        this.json = json;
    }

    @PostConstruct void iniciar() {
        registros.iniciar();
    }

    @PreDestroy void parar() {
        motor.parar();
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS)) executor.shutdownNow();
        } catch (InterruptedException ex) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    public List<EstadoProspeccao> historico(String email) {
        return registros.historico(email);
    }

    public EstadoProspeccao consultar(String email, long id) {
        return registros.consultar(email,id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
    }

    public synchronized Inicio agendar(String email, EntradaProspeccao entrada) {
        boolean vaga = "VAGAS".equals(entrada.tipo());
        String nicho = entrada.nicho() == null ? "" : entrada.nicho().strip();
        String regiao = entrada.regiao() == null ? "" : entrada.regiao().strip();
        if ((!vaga && entrada.tipo()!=null && !"LEADS".equals(entrada.tipo())) || (!vaga && entrada.vagas()!=null && !entrada.vagas().isNull())
                || (!vaga && (nicho.isEmpty() || regiao.isEmpty())) || nicho.length()>120
                || (!regiao.isEmpty() && !Municipios.contem(regiao)) || entrada.chave() == null
                || entrada.meta() == null || !entrada.meta().isIntegralNumber()
                || !entrada.meta().canConvertToInt() || entrada.meta().intValue() < 1)
            throw new ResponseStatusException(BAD_REQUEST);
        String tituloPdf = Relatorios.tituloValido(entrada.tituloPdf());
        var ids = usuarios.idsComPerfil(email);
        if (ids.isEmpty()) throw new ResponseStatusException(FORBIDDEN);
        var filtros = lerFiltros(entrada.filtrosSociais());
        var criterios = vaga ? CriteriosVaga.ler(entrada.vagas(),json) : null;
        if (vaga && !filtros.equals(Filtros.NENHUM)) throw new ResponseStatusException(BAD_REQUEST);
        var pedido = new PedidoPython(nicho, regiao, entrada.meta().intValue(),filtros,criterios);
        var chave = entrada.chave().toString();
        var anterior = registros.consultarPorChave(email,chave);
        if (!anterior.isEmpty()) {
            var estado = anterior.getFirst();
            if (!java.util.Objects.equals(estado.vagas(),criterios) || !estado.nicho().equals(pedido.nicho()) || !estado.regiao().equals(pedido.regiao()) || estado.meta()!=pedido.meta()
                    || !estado.filtrosSociais().equals(filtros) || !java.util.Objects.equals(estado.tituloPdf(), tituloPdf))
                throw new ResponseStatusException(CONFLICT);
            return new Inicio(estado, false);
        }
        conexoes.exigir(email,filtros);
        long id = registros.registrar(ids.getFirst(),chave,pedido.nicho(),pedido.regiao(),pedido.meta(),filtros,criterios,tituloPdf)
            .orElseThrow(() -> new ResponseStatusException(CONFLICT));
        var inicial = consultar(email,id);
        try { executor.execute(() -> executar(id,pedido)); }
        catch (java.util.concurrent.RejectedExecutionException ex) {
            relatorios.finalizar(id,"INTERROMPIDA");
            throw new ResponseStatusException(SERVICE_UNAVAILABLE);
        }
        return new Inicio(inicial,true);
    }

    private void executar(long id, PedidoPython pedido) {
        String fim = "INTERROMPIDA";
        try {
            motor.executar(pedido, evento -> {
                String tipo = pedido.vagas() == null ? "lead" : "vaga";
                if (!tipo.equals(evento.path("tipo").asText())) return;
                var lead = evento.required(tipo);
                String identidade = lead.path("url_maps").asText("").split("[?]",2)[0].strip();
                if (pedido.vagas()!=null) identidade = "Lever:ciandt:" + UUID.fromString(lead.required("idFonte").asText());
                else if (identidade.isEmpty())
                    identidade = (lead.path("nome").asText() + "|" + lead.path("cidade").asText(pedido.regiao())).toLowerCase(Locale.ROOT);
                registros.salvarResultado(id,evento.required("total").intValue(),identidade,lead);
            });
            fim = "CONCLUIDA";
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (java.io.IOException | RuntimeException ex) {
            org.slf4j.LoggerFactory.getLogger(Prospeccoes.class).warn("Execução {} interrompida ({})", id,ex.getClass().getSimpleName());
        } finally { relatorios.finalizar(id,fim); }
    }

    public List<ResultadoProspeccao> resultados(String email, Long id, boolean vagas) {
        if (id != null) consultar(email,id);
        return registros.resultados(email,id,vagas);
    }

    private static Filtros lerFiltros(JsonNode node) {
        if (node == null || node.isNull()) return Filtros.NENHUM;
        if (!node.isObject()) throw new ResponseStatusException(BAD_REQUEST);
        var nomes = Set.of("instagramVerificado","whatsappLinkPublicado","seguidoresMinimos");
        for (var campo : node.properties())
            if (!nomes.contains(campo.getKey()) || (!campo.getKey().equals("seguidoresMinimos") && !campo.getValue().isBoolean()))
                throw new ResponseStatusException(BAD_REQUEST);
        var minimo = node.get("seguidoresMinimos");
        if (minimo != null && !minimo.isNull() && (!minimo.isIntegralNumber() || !minimo.canConvertToInt() || minimo.intValue()<0))
            throw new ResponseStatusException(BAD_REQUEST);
        return new Filtros(node.path("instagramVerificado").asBoolean(),node.path("whatsappLinkPublicado").asBoolean(),
            minimo == null || minimo.isNull() ? null : minimo.intValue());
    }
}
