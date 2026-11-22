package br.com.urwork;

import br.com.urwork.config.BancoLocal;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class UrWorkApplication {
    public static void main(String[] args) {
        var app = new SpringApplication(UrWorkApplication.class);
        app.addInitializers(BancoLocal::configurar);
        app.run(args);
    }
}
