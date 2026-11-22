package br.com.urwork.dto;

import com.fasterxml.jackson.databind.JsonNode;

public record EstadoProspeccao(long id, String nicho, String regiao, int meta, int total, String estado, String criadaEm, String tituloPdf, String estadoPdf, Filtros filtrosSociais, String tipo, JsonNode vagas) {}
