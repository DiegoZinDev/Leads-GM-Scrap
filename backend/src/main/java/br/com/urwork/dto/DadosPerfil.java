package br.com.urwork.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DadosPerfil(@NotBlank String cpf, @NotBlank String finalidade,
                   @Size(max=120) String empresa, @Size(max=120) String ramo,
                   @Size(max=120) String servico, @Size(max=300000) String localidade,
                   @Size(max=120) String cargo, String modalidade) {}
