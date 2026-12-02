package com.epmapat.erp_epmapat.controlador;

import java.time.LocalDate;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.Locale;
import java.util.List;
import java.util.Map;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.epmapat.erp_epmapat.repositorio.AbonadosReporteConsulta;

@RestController
@RequestMapping("/abonados/reportes")
public class AbonadosReportesApi {
    private final AbonadosReporteConsulta consulta;

    public AbonadosReportesApi(AbonadosReporteConsulta consulta) {
        this.consulta = consulta;
    }

    @GetMapping("/medidores-antiguos")
    public Map<String, Object> medidoresAntiguos(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fechaCorte,
            @RequestParam(defaultValue = "7") int anios,
            @RequestParam(defaultValue = "5000") BigDecimal m3) {
        if (anios < 0 || m3.signum() < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Los años y m³ deben ser mayores o iguales a cero");
        }
        if (fechaCorte.getYear() < 1 || fechaCorte.getYear() > 9998 || anios >= fechaCorte.getYear()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La antigüedad debe permitir una fecha de instalación válida");
        }
        List<Map<String, Object>> detalle = consulta.medidoresAntiguos(fechaCorte, anios, m3);
        NumberFormat formato = NumberFormat.getNumberInstance(new Locale("es", "EC"));
        formato.setMaximumFractionDigits(Math.max(0, m3.scale()));
        return Map.of("fechaCorte", fechaCorte.toString(),
                "anios", anios, "m3", m3,
                "descripcion", "Cantidad total instalados mayores a " + anios + " años con lecturas acumuladas mayores a "
                        + formato.format(m3) + " m³ desde su instalación",
                "cantidad", detalle.size(), "detalle", detalle);
    }
}
