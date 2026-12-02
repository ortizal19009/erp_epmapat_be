package com.epmapat.erp_epmapat.servicio;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import javax.transaction.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import com.epmapat.erp_epmapat.repositorio.Fec_facturaR;

/** Rebuilds electronic details without deleting the header or its dependent records. */
@Service
public class FecFacturaRecreacionService {
    private final Fec_facturaR repository;
    private final Fec_facturaService generator;
    private final FecFacturaLogService logs;

    public FecFacturaRecreacionService(Fec_facturaR repository, Fec_facturaService generator,
            FecFacturaLogService logs) {
        this.repository = repository;
        this.generator = generator;
        this.logs = logs;
    }

    @Transactional
    public Map<String, Object> recrear(Long idfactura) {
        var original = repository.findForRecreacion(idfactura)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "No existe la factura electrónica " + idfactura));
        String estado = original.getEstado() == null ? "" : original.getEstado().trim().toUpperCase(java.util.Locale.ROOT);
        if (Set.of("A", "O", "X").contains(estado)
                || (original.getXmlautorizado() != null && !original.getXmlautorizado().isBlank())
                || original.getFechaAutorizacion() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La factura ya está autorizada. Utilice Obtener / actualizar XML autorizado, no Recrear.");
        }
        if ("P".equals(estado)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La factura está en proceso de autorización. Consulte su estado antes de recrearla.");
        }
        var response = new LinkedHashMap<>(generator.generarFecFactura(idfactura));
        if (!idfactura.equals(response.get("idfactura"))) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    String.valueOf(response.getOrDefault("message", "No se pudo reconstruir la factura electrónica")));
        }
        logs.registrar(idfactura, "I", "Factura electrónica recreada por administrador; estado anterior: " + estado);
        response.put("factura", repository.findById(idfactura).orElseThrow());
        return response;
    }
}
