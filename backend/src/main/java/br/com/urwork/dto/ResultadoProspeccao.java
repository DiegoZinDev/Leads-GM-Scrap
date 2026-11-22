package br.com.urwork.dto;

import com.fasterxml.jackson.databind.JsonNode;

public record ResultadoProspeccao(long execucao, String coletadoEm, JsonNode dados) {}
