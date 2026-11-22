package br.com.urwork.dto;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;

public record EntradaProspeccao(UUID chave, String nicho, String regiao, JsonNode meta, String tituloPdf, JsonNode filtrosSociais, String tipo, JsonNode vagas) {}
