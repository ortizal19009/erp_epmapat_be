package com.epmapat.erp_epmapat.tickets;

import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class TicketWorkflow {
    private TicketWorkflow() {}
    private static final Map<String, Set<String>> ALLOWED = Map.of(
        "PENDIENTE_ASIGNACION", Set.of("CANCELADO", "NO_PROCEDE"),
        "ASIGNADO", Set.of("EN_ATENCION", "CANCELADO", "NO_PROCEDE"),
        "EN_ATENCION", Set.of("EN_ESPERA", "RESUELTO", "CANCELADO", "NO_PROCEDE"),
        "EN_ESPERA", Set.of("EN_ATENCION", "RESUELTO"),
        "RESUELTO", Set.of("CERRADO", "EN_ATENCION"),
        "CERRADO", Set.of("EN_ATENCION"));
    public static void validate(String from, String to, String motivo) {
        if (motivo == null || motivo.isBlank() || !ALLOWED.getOrDefault(from, Set.of()).contains(to))
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Transicion no permitida o motivo vacio");
    }
}
