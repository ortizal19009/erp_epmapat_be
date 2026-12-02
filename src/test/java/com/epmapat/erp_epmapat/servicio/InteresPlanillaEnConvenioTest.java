package com.epmapat.erp_epmapat.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.epmapat.erp_epmapat.modelo.Facturas;
import com.epmapat.erp_epmapat.repositorio.FacturasR;
import com.epmapat.erp_epmapat.repositorio.InteresesR;
import com.epmapat.erp_epmapat.repositorio.TmpinteresxfacR;

class InteresPlanillaEnConvenioTest {
    private static final long ID = 42L;
    private static final LocalDate CORTE = LocalDate.of(2026, 12, 1);

    @Test
    void calculoIndividualSeDetieneAlMarcarLaFechaDelConvenio() {
        FacturaServicio facturas = mock(FacturaServicio.class);
        LecturaServicio lecturas = mock(LecturaServicio.class);
        Facturas factura = facturaEnConvenio();
        when(facturas.findById(ID)).thenReturn(Optional.of(factura));
        InteresServicio servicio = new InteresServicio();
        ReflectionTestUtils.setField(servicio, "s_factura", facturas);
        ReflectionTestUtils.setField(servicio, "s_lectura", lecturas);

        assertEquals(BigDecimal.ZERO, servicio.facturaid(ID));
        assertEquals(new BigDecimal("0.00"), servicio.calcularInteresFactura(ID, CORTE));
        verifyNoInteractions(lecturas);

        factura.setFechaconvenio(null);
        servicio.facturaid(ID);
        verify(lecturas).getForIntereses(ID);
    }

    @Test
    void interesTemporalNoConsultaNiActualizaPlanillasDelConvenio() {
        FacturasR facturas = mock(FacturasR.class);
        TmpinteresxfacR temporal = mock(TmpinteresxfacR.class);
        Facturas factura = facturaEnConvenio();
        when(facturas.findById(ID)).thenReturn(Optional.of(factura));
        when(facturas.findAllById(List.of(ID))).thenReturn(List.of(factura));
        TmpinteresxfacService servicio = new TmpinteresxfacService();
        ReflectionTestUtils.setField(servicio, "facturasR", facturas);
        ReflectionTestUtils.setField(servicio, "tmpinteresxfacR", temporal);

        assertEquals(BigDecimal.ZERO, servicio.findByIdFactura(ID));
        assertEquals(Map.of(), servicio.findByIdFacturas(List.of(ID)));
        assertEquals(BigDecimal.ZERO, servicio.upsertInteresFactura(ID));
        verifyNoInteractions(temporal);
    }

    @Test
    void recalculoPorIdsNoRecuperaElCacheDePlanillasExcluidas() {
        FacturasR facturas = mock(FacturasR.class);
        TmpinteresxfacR temporal = mock(TmpinteresxfacR.class);
        InteresBatchService servicio = new InteresBatchService(facturas, temporal, mock(InteresesR.class));
        when(facturas.getSinCobrarLiteByIds(List.of(ID))).thenReturn(List.of());

        assertEquals(Map.of(), servicio.recalcularInteresesPorFacturas(List.of(ID), CORTE));
        verifyNoInteractions(temporal);
    }

    private Facturas facturaEnConvenio() {
        Facturas factura = new Facturas();
        factura.setIdfactura(ID);
        factura.setFechaconvenio(CORTE.minusMonths(1));
        return factura;
    }
}
