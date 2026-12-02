package com.epmapat.erp_epmapat.tickets;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.http.MediaType;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
class TicketApiTest {
 @Test void invalidInputAndForbiddenAccessDoNotWrite() throws Exception {
  var service=mock(TicketService.class); var access=mock(TicketAccess.class);
  var mvc=MockMvcBuilders.standaloneSetup(new TicketApi(service,access)).setControllerAdvice(new TicketErrors()).build();
  mvc.perform(post("/api/v1/tickets").header("Idempotency-Key","k").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TICKET_VALIDATION"));
  when(access.require(any())).thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN,"Sin permiso"));
  mvc.perform(get("/api/v1/tickets/1")).andExpect(status().isForbidden());
  verifyNoInteractions(service);
 }
}
