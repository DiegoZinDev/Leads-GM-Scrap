package br.com.urwork.dto;

import jakarta.validation.constraints.*;

public record VerificacaoEmail(@NotNull @Pattern(regexp=ChallengeCadastro.FORMATO) String challenge,
                       @NotNull @Pattern(regexp="[0-9]{4}") String codigo) {}
