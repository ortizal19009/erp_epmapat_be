package com.epmapat.erp_epmapat.tickets;

import javax.validation.constraints.*;
import java.time.Instant;

public final class TicketDtos {
    private TicketDtos() {}
    public record Create(@NotBlank @Size(max=32) String canal,
        @NotNull @Positive Long tipoReclamoId, @Size(max=10000) @NotBlank String descripcion,
        @NotBlank @Size(max=200) String solicitante, @Size(max=500) String direccion) {}
    public record Assignment(@NotNull @PositiveOrZero Long version, @NotNull @Positive Long responsableUsuarioId, @NotBlank @Size(max=4000) String motivo) {}
    public record Transition(@NotNull @PositiveOrZero Long version,
        @NotBlank String estado, @NotBlank @Size(max=4000) String motivo,
        @Size(max=10000) String solucion) {}
    public record Ticket(long id, String folio, String estado, long version, String canal,
        long tipoReclamoId, String descripcion, String solicitante, String direccion, Long responsableUsuarioId,
        long creadoPor, Instant createdAt, Instant resolvedAt, Instant closedAt) {}
    public record Event(long id, String tipo, String estadoAnterior, String estadoNuevo,
        String motivo, String solucion, long actorUsuarioId, Instant ocurridoAt) {}
    public record Created(Ticket ticket, boolean replay) {}
}
