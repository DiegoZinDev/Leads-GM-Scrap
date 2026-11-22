package br.com.urwork.controller;

import br.com.urwork.service.Curriculos;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
class CurriculoController {
    private final Curriculos curriculos;

    CurriculoController(Curriculos curriculos) { this.curriculos = curriculos; }

    @PostMapping("/api/vagas/curriculo")
    JsonNode sugerir(@RequestParam MultipartFile arquivo) throws IOException {
        return curriculos.sugerir(arquivo);
    }
}
