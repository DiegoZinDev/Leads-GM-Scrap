package br.com.urwork.entity;

import jakarta.persistence.Embeddable;

@Embeddable
public record PerfilUsuario(String cpf, String finalidade, String empresa, String ramo,
                           String servico, String localidade, String cargo, String modalidade) {}
