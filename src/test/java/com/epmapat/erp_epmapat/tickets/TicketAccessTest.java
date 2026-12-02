package com.epmapat.erp_epmapat.tickets;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
class TicketAccessTest {
 @Test void optionsRequireVerifiedIdentityBeforeReadingCatalogs() {
  var jdbc=mock(JdbcTemplate.class); var access=new TicketAccess(jdbc);
  var ex=assertThrows(ResponseStatusException.class,()->access.options(new MockHttpServletRequest()));
  assertEquals(401,ex.getRawStatusCode()); verifyNoInteractions(jdbc);
 }
 @Test void operatorReceivesTypesButNotUserDirectory() {
  var jdbc=mock(JdbcTemplate.class); var req=new MockHttpServletRequest();req.setAttribute("jwtUserId",2L);
  when(jdbc.query(contains("JOIN usuarios u"),org.mockito.ArgumentMatchers.<RowMapper<TicketAccess.Actor>>any(),eq(2L))).thenReturn(List.of(new TicketAccess.Actor(2,false,false)));
  when(jdbc.query(startsWith("SELECT idtpreclamo"),org.mockito.ArgumentMatchers.<RowMapper<TicketAccess.Option>>any())).thenReturn(List.of(new TicketAccess.Option(1,"Fuga")));
  var result=new TicketAccess(jdbc).options(req);
  assertEquals(1,result.tipos().size());assertTrue(result.responsables().isEmpty());assertFalse(result.actor().supervisor());
  verify(jdbc,never()).query(contains("nomusu"),org.mockito.ArgumentMatchers.<RowMapper<TicketAccess.Option>>any());
 }
}
