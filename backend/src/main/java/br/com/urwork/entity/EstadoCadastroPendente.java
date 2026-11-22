package br.com.urwork.entity;

import java.time.Instant;

public record EstadoCadastroPendente(String email, String hash, Instant expiraEm, int tentativas,
                                     Instant ultimoEnvio, int reenvios) {}
