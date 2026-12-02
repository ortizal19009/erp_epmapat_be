package com.epmapat.erp_epmapat.nc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.fasterxml.jackson.databind.ObjectMapper;

class NcEndosoValidacionDestinoTest {
    @Test
    void permiteOtroResponsableSinOmitirEstadoNiCuentaOrigen() {
        JdbcTemplate db = mock(JdbcTemplate.class);
        when(db.queryForList("SELECT idabonado_abonados FROM ntacredito WHERE idntacredito=?", 103L))
                .thenReturn(List.of(Map.of("idabonado_abonados", 105697L)));
        String consulta = "SELECT estado,idresponsable FROM abonados WHERE idabonado=? FOR SHARE";
        when(db.queryForList(consulta, 1582L)).thenReturn(List.of(Map.of("estado", 1, "idresponsable", 2L)));
        when(db.queryForList(consulta, 7441L)).thenReturn(List.of(Map.of("estado", 1, "idresponsable", 3L)));
        when(db.queryForList(consulta, 102024L)).thenReturn(List.of(Map.of("estado", 3, "idresponsable", 2L)));
        NcEndosoService servicio = new NcEndosoService(db, new ObjectMapper(), true, BigDecimal.TEN, true);
        assertEquals(new NcEndosoService.ValidacionDestino(true, null), servicio.validarDestinoDeNota(103L, 1582L));
        assertEquals(new NcEndosoService.ValidacionDestino(true, null), servicio.validarDestinoDeNota(103L, 7441L));
        assertEquals(new NcEndosoService.ValidacionDestino(false, "La cuenta destino no está activa para recibir endosos."),
                servicio.validarDestinoDeNota(103L, 102024L));
        assertEquals(new NcEndosoService.ValidacionDestino(false, "La cuenta destino es la misma cuenta de origen."),
                servicio.validarDestinoDeNota(103L, 105697L));
    }

    @Test
    void distingueCuentasActivasDelMismoResponsableYDestinosNoElegibles() {
        JdbcTemplate db = mock(JdbcTemplate.class);
        when(db.queryForList("SELECT idabonado_abonados FROM ntacredito WHERE idntacredito=?", 3L))
                .thenReturn(List.of(Map.of("idabonado_abonados", 4389L)));
        when(db.queryForList("SELECT idresponsable FROM abonados WHERE idabonado=?", 4389L))
                .thenReturn(List.of(Map.of("idresponsable", 3946L)));
        String destino = "SELECT estado,idresponsable FROM abonados WHERE idabonado=? FOR SHARE";
        when(db.queryForList(destino, 1582L)).thenReturn(List.of(Map.of("estado", 1, "idresponsable", 6582L)));
        when(db.queryForList(destino, 102024L)).thenReturn(List.of(Map.of("estado", 3, "idresponsable", 6582L)));
        when(db.queryForList(destino, 12345L)).thenReturn(List.of(Map.of("estado", 1, "idresponsable", 3946L)));
        NcEndosoService servicio = new NcEndosoService(db, new ObjectMapper(), true, BigDecimal.TEN, false);

        assertEquals(new NcEndosoService.ValidacionDestino(false,
                "La cuenta destino tiene un responsable distinto al de la cuenta de origen."),
                servicio.validarDestinoDeNota(3L, 1582L));
        assertEquals(new NcEndosoService.ValidacionDestino(false,
                "La cuenta destino no está activa para recibir endosos."),
                servicio.validarDestinoDeNota(3L, 102024L));
        assertEquals(new NcEndosoService.ValidacionDestino(true, null),
                servicio.validarDestinoDeNota(3L, 12345L));
    }
}
