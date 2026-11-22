package br.com.urwork.dto;

public record Filtros(boolean instagramVerificado, boolean whatsappLinkPublicado, Integer seguidoresMinimos) {
    public static final Filtros NENHUM = new Filtros(false,false,null);
}
