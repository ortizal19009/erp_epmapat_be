package com.epmapat.erp_epmapat.tickets;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.web.server.ResponseStatusException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;

class TicketCoreTest {
    @Test void workflowRejectsBypassAndBlankReason() {
        assertThrows(ResponseStatusException.class,()->TicketWorkflow.validate("PENDIENTE_ASIGNACION","CERRADO","cierre"));
        assertThrows(ResponseStatusException.class,()->TicketWorkflow.validate("EN_ATENCION","RESUELTO"," "));
        assertDoesNotThrow(()->TicketWorkflow.validate("EN_ATENCION","RESUELTO","Reparacion completa"));
        assertDoesNotThrow(()->TicketWorkflow.validate("CERRADO","EN_ATENCION","Reincidencia"));
    }
    @Test void paginationRejectsUnboundedQueries() {
        var service=new TicketService(mock(JdbcTemplate.class),new ObjectMapper());
        assertThrows(ResponseStatusException.class,()->service.list(0,101,new TicketAccess.Actor(1,false,false)));
    }
    @Test void missingIdempotencyKeyDoesNotWrite() {
        var jdbc=mock(JdbcTemplate.class);
        var service=new TicketService(jdbc,new ObjectMapper());
        assertThrows(ResponseStatusException.class,()->service.create(new TicketDtos.Create("PRESENCIAL",1L,"Fuga","Solicitante",null)," ",new TicketAccess.Actor(2,false,false)));
        verifyNoInteractions(jdbc);
    }
    @Test void resolutionWithoutSolutionAndStaleVersionDoNotWrite() {
        var jdbc=mock(JdbcTemplate.class);
        var ticket=new TicketDtos.Ticket(1,"AT-2026-000001","EN_ATENCION",3,"PRESENCIAL",1,"Fuga","Persona",null,2L,2,Instant.now(),null,null);
        when(jdbc.query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<TicketDtos.Ticket>>any(),eq(1L),eq(2L),eq(2L),eq(true))).thenReturn(List.of(ticket));
        var service=new TicketService(jdbc,new ObjectMapper());
        var actor=new TicketAccess.Actor(2,true,true);
        var stale=assertThrows(ResponseStatusException.class,()->service.transition(1,new TicketDtos.Transition(2L,"RESUELTO","Listo","Solucion"),actor));
        assertEquals(409,stale.getRawStatusCode());
        var missing=assertThrows(ResponseStatusException.class,()->service.transition(1,new TicketDtos.Transition(3L,"RESUELTO","Listo",null),actor));
        assertEquals(422,missing.getRawStatusCode());
        verify(jdbc,never()).update(anyString(),any(Object[].class));
    }
}
