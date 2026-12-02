package com.epmapat.erp_epmapat.tickets;

import java.net.URI;
import java.util.List;
import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import lombok.RequiredArgsConstructor;
import static com.epmapat.erp_epmapat.tickets.TicketDtos.*;

@RestController
@RequestMapping(value="/api/v1/tickets", produces="application/json")
@RequiredArgsConstructor
@ConditionalOnProperty(name="erp.tickets.enabled",havingValue="true")
public class TicketApi {
    private final TicketService service;
    private final TicketAccess access;
    @GetMapping("/opciones") public TicketAccess.Options options(HttpServletRequest request) {return access.options(request);}
    @PostMapping
    public ResponseEntity<Ticket> create(@Valid @RequestBody Create body,@RequestHeader("Idempotency-Key") String key,HttpServletRequest request) {
        Created result=service.create(body,key,access.require(request));
        return ResponseEntity.status(result.replay()?200:201).location(URI.create(request.getContextPath()+"/api/v1/tickets/"+result.ticket().id())).body(result.ticket());
    }
    @GetMapping public List<Ticket> list(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,HttpServletRequest request) {
        return service.list(page,size,access.require(request));
    }
    @GetMapping("/{id}") public Ticket get(@PathVariable long id,HttpServletRequest request) {return service.get(id,access.require(request));}
    @GetMapping("/{id}/historial") public List<Event> history(@PathVariable long id,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,HttpServletRequest request) {return service.history(id,page,size,access.require(request));}
    @PostMapping("/{id}/asignaciones") public Ticket assign(@PathVariable long id,@Valid @RequestBody Assignment body,HttpServletRequest request) {return service.assign(id,body,access.require(request));}
    @PostMapping("/{id}/transiciones") public Ticket transition(@PathVariable long id,@Valid @RequestBody Transition body,HttpServletRequest request) {return service.transition(id,body,access.require(request));}
}
