package com.epmapat.erp_epmapat.tickets;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;
import javax.servlet.FilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import com.epmapat.erp_epmapat.seguridad.JwtAuthenticationFilter;
import com.epmapat.erp_epmapat.seguridad.JwtService;
class TicketSecurityTest {
 @Test void ticketsRequireTokenInWarContext() throws Exception {
  var filter=new JwtAuthenticationFilter(mock(JwtService.class));
  for(String suffix:new String[]{"","/1","/1/transiciones","/1/asignaciones"}) {
   var req=new MockHttpServletRequest("POST","/erp/api/v1/tickets"+suffix);req.setContextPath("/erp");
   var res=new MockHttpServletResponse();var chain=mock(FilterChain.class);
   filter.doFilter(req,res,chain); assertEquals(401,res.getStatus());verifyNoInteractions(chain);
  }
 }
 @Test void disabledByDefaultDoesNotRequireDatabaseOrExposeController() {
  new ApplicationContextRunner().withUserConfiguration(TicketApi.class,TicketService.class,TicketAccess.class)
   .run(ctx->{assertNull(ctx.getStartupFailure());assertFalse(ctx.containsBean("ticketApi"));assertEquals(0,ctx.getBeansOfType(TicketService.class).size());});
 }
}
