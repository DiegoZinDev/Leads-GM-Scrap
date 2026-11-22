package br.com.urwork.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

public record CadastroConta(@NotBlank @Size(max=80) String username, @NotBlank @Email @Pattern(regexp="(?i)[^@]+@(?:gmail\\.com|(?:outlook|hotmail|yahoo)\\.com(?:\\.br)?|live\\.com|icloud\\.com|(?:uol|bol|terra)\\.com\\.br)") @Size(max=254) String email,
                    @NotBlank @Size(max=8) @Pattern(regexp="(?=.*\\p{Lu})(?=.*[\\p{P}\\p{S}])(?=(?:[^0-9]*[0-9]){2}).*") String password, @Valid @NotNull DadosPerfil perfil) {}
