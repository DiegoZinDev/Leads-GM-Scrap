package br.com.urwork.service;

import br.com.urwork.dto.DadosPerfil;
import br.com.urwork.entity.PerfilUsuario;
import java.util.HashSet;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class ValidacaoPerfil {
    static PerfilUsuario validar(DadosPerfil dados) {
        String documento = validarCpf(dados.cpf());
        String finalidade = dados.finalidade();
        return switch (finalidade) {
            case "EMPRESA" -> new PerfilUsuario(documento, finalidade, exigir(dados.empresa()), exigir(dados.ramo()),
                    null, null, null, null);
            case "FREELANCER" -> new PerfilUsuario(documento, finalidade, null, null,
                    exigir(dados.servico()), validarLocais(dados.localidade()), null, null);
            case "EMPREGO" -> {
                if (!"PRESENCIAL".equals(dados.modalidade()) && !"HIBRIDO".equals(dados.modalidade()) && !"REMOTO".equals(dados.modalidade())) {
                    throw invalido();
                }
                yield new PerfilUsuario(documento, finalidade, null, exigir(dados.ramo()), null,
                        validarLocais(dados.localidade()), exigir(dados.cargo()), dados.modalidade());
            }
            default -> throw invalido();
        };
    }

    private static String validarLocais(String valor) {
        String locais = exigir(valor);
        var selecionados = new HashSet<String>();
        if (!locais.lines().allMatch(l -> Municipios.contem(l) && selecionados.add(l))) throw invalido();
        return locais;
    }

    private static String exigir(String valor) {
        if (valor == null || valor.isBlank()) throw invalido();
        return valor.strip();
    }

    private static String validarCpf(String entrada) {
        if (!entrada.matches("[0-9]{11}|[0-9]{3}\\.[0-9]{3}\\.[0-9]{3}-[0-9]{2}")) throw invalido();
        String cpf = entrada.replace(".", "").replace("-", "");
        if (cpf.chars().distinct().count() == 1) throw invalido();
        for (int pos = 9; pos <= 10; pos++) {
            int soma = 0;
            for (int i = 0; i < pos; i++) soma += (cpf.charAt(i) - '0') * (pos + 1 - i);
            int digito = soma * 10 % 11 % 10;
            if (cpf.charAt(pos) - '0' != digito) throw invalido();
        }
        return cpf;
    }

    private static ResponseStatusException invalido() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "CPF ou dados do perfil inválidos.");
    }
}
