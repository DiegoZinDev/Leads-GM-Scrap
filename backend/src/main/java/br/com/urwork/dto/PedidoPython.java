package br.com.urwork.dto;

import com.fasterxml.jackson.databind.JsonNode;

public record PedidoPython(String nicho, String regiao, int meta, Filtros filtrosSociais, JsonNode vagas) {
    public PedidoPython(String nicho, String regiao, int meta) { this(nicho,regiao,meta,Filtros.NENHUM,null); }
    public PedidoPython {
        if (meta < 1 || nicho == null || regiao == null || (vagas == null && (nicho.isBlank() || regiao.isBlank())))
            throw new IllegalArgumentException("Informe nicho, região e uma meta positiva.");
    }
}
