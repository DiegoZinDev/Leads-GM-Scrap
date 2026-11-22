package br.com.urwork.contas;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.*;
import java.sql.DriverManager;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = "URWORK_SMTP_FROM=urwork@example.com")
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class ContaIntegrationTest {
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry config) throws Exception {
        Path file = Files.createTempFile("zin-contas-", ".db");
        file.toFile().deleteOnExit();
        try (var banco = DriverManager.getConnection("jdbc:sqlite:" + file); var sql = banco.createStatement()) {
            sql.execute("""
                CREATE TABLE usuario(id_usuario INTEGER PRIMARY KEY, username TEXT NOT NULL COLLATE NOCASE UNIQUE,
                    email TEXT NOT NULL COLLATE NOCASE UNIQUE, senha TEXT NOT NULL, token TEXT)
                """);
            try (var insert = banco.prepareStatement("INSERT INTO usuario VALUES (42,'Legado','legado@example.com',?,'existente')")) {
                insert.setString(1, new Seguranca().passwordEncoder().encode("senha-antiga"));
                insert.executeUpdate();
            }
        }
        config.add("spring.datasource.url", () -> "jdbc:sqlite:" + file);
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @Autowired MigracaoContas migracao;
    @MockitoBean JavaMailSender smtp;

    @Test void cicloDaConta() throws Exception {
        MockHttpSession session = new MockHttpSession();
        var token = csrf(session);
        String cadastro = """
            {"username":"Ana Silva","email":"Ana@gmail.com","password":"Abcd!123",
             "perfil":{"cpf":"000.000.001-91","finalidade":"EMPRESA","empresa":"Loja","ramo":"Varejo"}}
            """;
        mvc.perform(get("/api/auth/sessao")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/cadastro").contentType("application/json").content(cadastro))
            .andExpect(status().isForbidden());
        String challenge = criarPendencia(session, cadastro);
        for (String invalida : new String[]{"Abcde!123","abcd!123","Abcde123","Abcdef!1"}) {
            cadastrar(session, cadastro.replace("Abcd!123", invalida)).andExpect(status().isBadRequest());
        }
        cadastrar(session, cadastro.replace("Ana@gmail.com", "email-invalido")).andExpect(status().isBadRequest());
        String homonimo = cadastro.replace("Ana@gmail.com","outra@minhaagencia.com.br").replace("Abcd!123","A!12").replace("000.000.001-91","00000000272");
        cadastrar(session, homonimo).andExpect(status().isCreated());
        cadastrar(session, cadastro.replace("000.000.001-91","00000000353")).andExpect(status().isConflict());
        mvc.perform(post("/api/auth/login").session(session).header("X-CSRF-TOKEN",token)
            .param("email","ana@gmail.com").param("password","incorreta")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").session(session).header("X-CSRF-TOKEN",token)
            .param("email","ana@gmail.com").param("password","Abcd!123")).andExpect(status().isUnauthorized());

        String codigo = codigoEnviado("ana@gmail.com");
        assertNotEquals(codigo, db.queryForObject("SELECT codigo_hash FROM cadastro_pendente WHERE challenge = ?",
                String.class, challenge));
        assertNotEquals("Abcd!123", db.queryForObject("SELECT senha FROM cadastro_pendente WHERE challenge = ?",
                String.class, challenge));
        mvc.perform(post("/api/auth/verificar-email").contentType("application/json")
                .content(json.writeValueAsString(Map.of("challenge", challenge, "codigo", codigo))))
            .andExpect(status().isForbidden());
        verificar(session, challenge, codigo).andExpect(status().isNoContent());
        verificar(session, challenge, codigo).andExpect(status().isNotFound());
        cadastrar(session, cadastro.replace("Ana@gmail.com","terceira@gmail.com"))
            .andExpect(status().isConflict());
        mvc.perform(post("/api/auth/login").session(session).header("X-CSRF-TOKEN",token)
            .param("email","ANA@gmail.com").param("password","Abcd!123")).andExpect(status().isNoContent());
        mvc.perform(get("/api/auth/sessao").session(session)).andExpect(status().isOk())
            .andExpect(jsonPath("$.username").value("Ana Silva")).andExpect(jsonPath("$.perfilCompleto").value(true))
            .andExpect(jsonPath("$.senha").doesNotExist()).andExpect(jsonPath("$.cpf").doesNotExist());
        mvc.perform(post("/api/auth/logout").session(session).header("X-CSRF-TOKEN",csrf(session)))
            .andExpect(status().isNoContent());
        org.junit.jupiter.api.Assertions.assertTrue(session.isInvalid());
    }

    @Test void disponibilidadeValidaAntesDoCadastro() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String token = csrf(session);
        mvc.perform(post("/api/auth/disponibilidade").contentType("application/json")
            .content("{\"email\":\"novo@empresa.com.br\"}")).andExpect(status().isForbidden());
        for (String campo : new String[]{"\"email\":\"novo@empresa.com.br\"", "\"cpf\":\"12345678909\""}) {
            mvc.perform(post("/api/auth/disponibilidade").session(session).header("X-CSRF-TOKEN", token)
                .contentType("application/json").content("{" + campo + "}")).andExpect(status().isNoContent());
        }
        String cadastro = """
            {"username":"Empresa Nova","email":"novo@empresa.com.br","password":"Abcd!123",
             "perfil":{"cpf":"12345678909","finalidade":"EMPRESA","empresa":"Loja","ramo":"Varejo"}}
            """;
        String challenge = criarPendencia(session, cadastro);
        verificar(session, challenge, codigoEnviado("novo@empresa.com.br")).andExpect(status().isNoContent());
        for (String campo : new String[]{"\"email\":\"NOVO@EMPRESA.COM.BR\"", "\"cpf\":\"123.456.789-09\""}) {
            mvc.perform(post("/api/auth/disponibilidade").session(session).header("X-CSRF-TOKEN", token)
                .contentType("application/json").content("{" + campo + "}")).andExpect(status().isConflict());
        }
        for (String corpo : new String[]{"{}", "{\"email\":\"invalido\"}", "{\"cpf\":\"123\"}",
                "{\"email\":\"novo@empresa.com.br\",\"cpf\":\"12345678909\"}"}) {
            mvc.perform(post("/api/auth/disponibilidade").session(session).header("X-CSRF-TOKEN", token)
                .contentType("application/json").content(corpo)).andExpect(status().isBadRequest());
        }
    }

    @Test void contaAntigaMantemAcessoECompletaPerfilUmaVez() throws Exception {
        migracao.afterPropertiesSet();
        assertEquals("existente", db.queryForObject("SELECT token FROM usuario WHERE id_usuario = 42", String.class));
        MockHttpSession session = new MockHttpSession();
        mvc.perform(post("/api/auth/login").session(session).header("X-CSRF-TOKEN",csrf(session))
            .param("email","legado@example.com").param("password","senha-antiga")).andExpect(status().isNoContent());
        mvc.perform(get("/api/auth/sessao").session(session)).andExpect(jsonPath("$.perfilCompleto").value(false));
        String perfil = """
            {"cpf":"00000000434","finalidade":"FREELANCER","servico":"Design","localidade":"Campinas - SP"}
            """;
        for (int expected : new int[]{204,409}) {
            mvc.perform(post("/api/auth/perfil").session(session).header("X-CSRF-TOKEN",csrf(session))
                .contentType("application/json").content(perfil)).andExpect(status().is(expected));
        }
        mvc.perform(get("/api/auth/sessao").session(session)).andExpect(jsonPath("$.perfilCompleto").value(true));
        assertEquals("00000000434", db.queryForObject("SELECT cpf FROM usuario WHERE id_usuario=42", String.class));
    }

    @Test void camposDependemDaFinalidadeEDocumentoValido() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String cadastro = """
            {"username":"A Pessoa","email":"perfil@gmail.com","password":"Abcd!123",
             "perfil":{"cpf":"00000000515","finalidade":"EMPREGO","cargo":"Dev","ramo":"TI","localidade":"Vitória - ES","modalidade":"HIBRIDO"}}
            """;
        for (var troca : Map.of("00000000515","11111111111", "HIBRIDO","OUTRO", "EMPREGO","EMPRESA",
                "Dev"," ", "TI","", "Vitória - ES"," ").entrySet()) {
            cadastrar(session, cadastro.replace(troca.getKey(),troca.getValue())).andExpect(status().isBadRequest());
        }
        cadastrar(session, cadastro.replace("00000000515", "00000000516")).andExpect(status().isBadRequest());
        cadastrar(session, cadastro.replace("Vitória - ES", "Campinas - MG")).andExpect(status().isBadRequest());
        cadastrar(session, cadastro.replace("Vitória - ES", "Brasil")).andExpect(status().isBadRequest());
        String locais = "Belo Horizonte - MG\nCampinas - SP";
        String challenge = criarPendencia(session, cadastro.replace("\"Vitória - ES\"", json.writeValueAsString(locais)));
        verificar(session, challenge, codigoEnviado("perfil@gmail.com")).andExpect(status().isNoContent());
        assertEquals(locais, db.queryForObject("select localidade from usuario where email = 'perfil@gmail.com'", String.class));
    }

    @Test void limitaTentativasMesmoAposReenvio() throws Exception {
        var session = new MockHttpSession();
        String endereco = "tentativas@example.com";
        String challenge = criarPendencia(session, empresa(endereco, "00000000604"));
        String anterior = codigoEnviado(endereco);
        String errado = anterior.equals("0000") ? "1111" : "0000";
        verificar(session, challenge, errado).andExpect(status().isBadRequest());
        reenviar(session, challenge).andExpect(status().isTooManyRequests());
        liberarReenvio(challenge);
        reenviar(session, challenge).andExpect(status().isNoContent());
        String novo = codigoEnviado(endereco);
        assertNotEquals(anterior, novo);
        for (int i = 0; i < 3; i++) {
            verificar(session, challenge, anterior).andExpect(status().isBadRequest());
        }
        verificar(session, challenge, anterior).andExpect(status().isLocked());
        verificar(session, challenge, novo).andExpect(status().isLocked());
        reenviar(session, challenge).andExpect(status().isLocked());
    }

    @Test void limitaReenviosEPermiteNovoCadastroAposExpirar() throws Exception {
        var session = new MockHttpSession();
        String endereco = "expirado@example.com";
        String cadastro = empresa(endereco, "00000000787");
        String challenge = criarPendencia(session, cadastro);
        for (int i = 0; i < 5; i++) {
            liberarReenvio(challenge);
            reenviar(session, challenge).andExpect(status().isNoContent());
        }
        reenviar(session, challenge).andExpect(status().isLocked());
        db.update("UPDATE cadastro_pendente SET expira_em = ? WHERE challenge = ?", Instant.EPOCH.toString(), challenge);
        verificar(session, challenge, codigoEnviado(endereco)).andExpect(status().isNotFound());
        reenviar(session, challenge).andExpect(status().isNotFound());
        String substituto = criarPendencia(session, cadastro);
        assertNotEquals(challenge, substituto);
        verificar(session, substituto, codigoEnviado(endereco)).andExpect(status().isNoContent());
    }

    @Test void falhaDeSmtpPermiteRepetirCadastroEPreservaCodigoAnterior() throws Exception {
        var session = new MockHttpSession();
        String endereco = "smtp@example.com";
        String cadastro = empresa(endereco, "00000000868");
        doThrow(new MailSendException("SMTP indisponível")).when(smtp).send(any(SimpleMailMessage.class));
        cadastrar(session, cadastro).andExpect(status().isServiceUnavailable());
        assertEquals(0, db.queryForObject("SELECT count(*) FROM cadastro_pendente WHERE email = ?", Integer.class, endereco));
        assertEquals(0, db.queryForObject("SELECT count(*) FROM usuario WHERE email = ?", Integer.class, endereco));
        reset(smtp);
        String challenge = criarPendencia(session, cadastro);
        String codigo = codigoEnviado(endereco);
        liberarReenvio(challenge);
        doThrow(new MailSendException("SMTP indisponível")).when(smtp).send(any(SimpleMailMessage.class));
        reenviar(session, challenge).andExpect(status().isServiceUnavailable());
        verificar(session, challenge, codigo).andExpect(status().isNoContent());
    }

    @Test void cpfCompartilhadoEntrePendenciasSoAtivaUmaConta() throws Exception {
        var session = new MockHttpSession();
        String primeiro = criarPendencia(session, empresa("cpf1@example.com", "00000000949"));
        String segundo = criarPendencia(session, empresa("cpf2@example.com", "00000000949"));
        verificar(session, primeiro, codigoEnviado("cpf1@example.com")).andExpect(status().isNoContent());
        verificar(session, segundo, codigoEnviado("cpf2@example.com"))
                .andExpect(status().isConflict()).andExpect(content().string(""));
        assertEquals(1, db.queryForObject("SELECT count(*) FROM usuario WHERE cpf = '00000000949'", Integer.class));
        assertEquals(1, db.queryForObject("SELECT count(*) FROM cadastro_pendente WHERE challenge = ?", Integer.class, segundo));
    }

    private String criarPendencia(MockHttpSession session, String dados) throws Exception {
        String resposta = cadastrar(session, dados).andExpect(status().isCreated())
                .andExpect(jsonPath("$.codigo").doesNotExist()).andReturn().getResponse().getContentAsString();
        var payload = json.readTree(resposta);
        assertEquals(1, payload.size());
        return payload.get("challenge").asText();
    }

    private ResultActions verificar(MockHttpSession session, String challenge, String codigo) throws Exception {
        return mvc.perform(post("/api/auth/verificar-email").session(session).header("X-CSRF-TOKEN", csrf(session))
                .contentType("application/json").content(json.writeValueAsString(Map.of("challenge", challenge, "codigo", codigo))));
    }

    private ResultActions reenviar(MockHttpSession session, String challenge) throws Exception {
        return mvc.perform(post("/api/auth/reenviar-codigo").session(session).header("X-CSRF-TOKEN", csrf(session))
                .contentType("application/json").content(json.writeValueAsString(Map.of("challenge", challenge))));
    }

    private void liberarReenvio(String challenge) {
        db.update("UPDATE cadastro_pendente SET ultimo_envio = ? WHERE challenge = ?", Instant.EPOCH.toString(), challenge);
    }

    private String codigoEnviado(String endereco) {
        var mensagens = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(smtp, atLeastOnce()).send(mensagens.capture());
        var mensagem = mensagens.getAllValues().stream().filter(m -> endereco.equals(m.getTo()[0])).toList().getLast();
        var codigo = java.util.regex.Pattern.compile("\\b[0-9]{4}\\b").matcher(mensagem.getText());
        assertTrue(codigo.find());
        return codigo.group();
    }

    private static String empresa(String email, String cpf) {
        return """
            {"username":"Empresa Nova","email":"%s","password":"Abcd!123",
             "perfil":{"cpf":"%s","finalidade":"EMPRESA","empresa":"Loja","ramo":"Varejo"}}
            """.formatted(email, cpf);
    }

    private ResultActions cadastrar(MockHttpSession session, String dados) throws Exception {
        return mvc.perform(post("/api/auth/cadastro").session(session).header("X-CSRF-TOKEN",csrf(session))
                .contentType("application/json").content(dados));
    }

    private String csrf(MockHttpSession session) throws Exception {
        String result = mvc.perform(get("/api/auth/csrf").session(session)).andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        return json.readTree(result).get("token").asText();
    }
}
