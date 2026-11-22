package br.com.urwork.config;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

public class AmbienteProjeto implements EnvironmentPostProcessor, Ordered {
    @Override
    public int getOrder() {
        return ConfigDataEnvironmentPostProcessor.ORDER - 1;
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment ambiente, SpringApplication app) {
        Path arquivo = dotenv(Path.of("").toAbsolutePath());
        ambiente.getPropertySources().addLast(new MapPropertySource("ambienteProjeto",
                Map.of("spring.config.import", "optional:" + arquivo.toUri() + "[.properties]")));
    }

    static Path dotenv(Path diretorio) {
        Path raiz = diretorio.endsWith("backend") && Files.isRegularFile(diretorio.resolve("pom.xml"))
                ? diretorio.getParent() : diretorio;
        return raiz.resolve(".env");
    }
}
