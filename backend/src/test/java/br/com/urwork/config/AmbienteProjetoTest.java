package br.com.urwork.config;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertEquals;

class AmbienteProjetoTest {
    @TempDir Path pai;

    @Test void selecionaSomenteEnvDaRaiz() throws Exception {
        Files.createFile(pai.resolve(".env"));
        Path raiz = Files.createDirectory(pai.resolve("urwork"));
        Path backend = Files.createDirectory(raiz.resolve("backend"));
        Files.createFile(backend.resolve("pom.xml"));
        Files.createFile(backend.resolve(".env"));

        assertEquals(raiz.resolve(".env"), AmbienteProjeto.dotenv(raiz));
        assertEquals(raiz.resolve(".env"), AmbienteProjeto.dotenv(backend));
    }
}
