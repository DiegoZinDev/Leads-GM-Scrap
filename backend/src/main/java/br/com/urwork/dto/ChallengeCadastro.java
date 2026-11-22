package br.com.urwork.dto;

import jakarta.validation.constraints.*;

public record ChallengeCadastro(@NotNull @Pattern(regexp=ChallengeCadastro.FORMATO) String challenge) {
    static final String FORMATO = "[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}";
}
