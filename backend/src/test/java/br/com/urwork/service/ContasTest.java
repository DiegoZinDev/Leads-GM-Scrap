package br.com.urwork.service;

import br.com.urwork.repository.ConsultaUsuarios;
import br.com.urwork.repository.Usuarios;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.sqlite.SQLiteErrorCode;
import org.sqlite.SQLiteException;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ContasTest {
    @Test void relancaFalhaDeIntegridadeSemDuplicidade() {
        var pendencias = mock(CadastroPendente.class);
        var contas = new Contas(mock(Usuarios.class), mock(ConsultaUsuarios.class), pendencias);
        var falha = new DataIntegrityViolationException("Falha de teste",
                new SQLiteException("Restrição CHECK violada", SQLiteErrorCode.SQLITE_CONSTRAINT_CHECK));
        when(pendencias.verificar("challenge", "1234")).thenThrow(falha);

        assertSame(falha, assertThrows(DataIntegrityViolationException.class,
                () -> contas.verificarEmail("challenge", "1234")));
    }
}
