package br.com.urwork.dto;

import java.util.List;

public record EstadoConexao(RedeSocial rede, String estado, List<Filtro> capacidades) {
    public enum Filtro { INSTAGRAM_VERIFICADO, SEGUIDORES_MINIMOS, WHATSAPP_LINK_PUBLICADO }
}
