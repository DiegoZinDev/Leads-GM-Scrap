package br.com.urwork.dto;

import jakarta.validation.constraints.*;

public record DisponibilidadeConta(@Email @Size(max=254) String email, String cpf) {}
