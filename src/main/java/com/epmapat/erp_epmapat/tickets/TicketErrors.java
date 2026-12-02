package com.epmapat.erp_epmapat.tickets;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.CannotAcquireLockException;

@RestControllerAdvice(assignableTypes=TicketApi.class)
public class TicketErrors {
    public record Error(String code, String message, List<Map<String,String>> fieldErrors, String correlationId) {}
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Error> business(ResponseStatusException ex) {
        return response(ex.getRawStatusCode(), "TICKET_"+ex.getRawStatusCode(), ex.getReason(), List.of());
    }
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Error> validation(MethodArgumentNotValidException ex) {
        var fields=ex.getBindingResult().getFieldErrors().stream()
            .map(e->Map.of("field",e.getField(),"message",e.getDefaultMessage()==null?"Invalido":e.getDefaultMessage())).toList();
        return response(400,"TICKET_VALIDATION","Datos invalidos",fields);
    }
    @ExceptionHandler({HttpMessageNotReadableException.class, MissingRequestHeaderException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<Error> malformed(Exception ex) {
        return response(400,"TICKET_REQUEST","Solicitud invalida o incompleta",List.of());
    }
    @ExceptionHandler(CannotAcquireLockException.class)
    ResponseEntity<Error> lock(Exception ex) {
        return response(409,"TICKET_BUSY","Operacion concurrente; reintente con la misma clave",List.of());
    }
    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<Error> database(Exception ex) {
        return response(500,"TICKET_STORAGE","No se pudo completar la operacion",List.of());
    }
    private ResponseEntity<Error> response(int status,String code,String message,List<Map<String,String>> fields) {
        return ResponseEntity.status(status).contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(new Error(code,message,fields,UUID.randomUUID().toString()));
    }
}
