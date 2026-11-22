package br.com.urwork.dto;

public enum RedeSocial {
    INSTAGRAM("instagram_basic"), WHATSAPP("whatsapp_business_management");
    private final String permissao;
    RedeSocial(String permissao) { this.permissao = permissao; }

    public String permissao() { return permissao; }
}
