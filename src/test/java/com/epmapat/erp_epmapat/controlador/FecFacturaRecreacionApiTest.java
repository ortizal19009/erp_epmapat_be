package com.epmapat.erp_epmapat.controlador;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import com.epmapat.erp_epmapat.seguridad.WebAccessGuard;
import com.epmapat.erp_epmapat.servicio.FecFacturaRecreacionService;
import java.util.Map;
class FecFacturaRecreacionApiTest {
 final FecFacturaRecreacionService service=mock(FecFacturaRecreacionService.class);
 private MockMvc mvc() {
  var controller=new Fec_facturaApi();ReflectionTestUtils.setField(controller,"recreacionService",service);ReflectionTestUtils.setField(controller,"webAccessGuard",new WebAccessGuard());
  return MockMvcBuilders.standaloneSetup(controller).build();
 }
 @Test void onlyAnAuthenticatedAdministratorCanRecreate() throws Exception {
  mvc().perform(post("/fec_factura/17/recrear").accept("application/json")).andExpect(status().isUnauthorized());
  mvc().perform(post("/fec_factura/17/recrear").requestAttr("jwtUserId",2L).accept("application/json")).andExpect(status().isForbidden());
  verifyNoInteractions(service);
 }
 @Test void exposesTheSpecificConflictToTheUi() throws Exception {
  when(service.recrear(17L)).thenThrow(new ResponseStatusException(HttpStatus.CONFLICT,"Factura autorizada"));
  mvc().perform(post("/fec_factura/17/recrear").requestAttr("jwtUserId",1L).accept("application/json")).andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("Factura autorizada"));
 }
 @Test void returnsTheRecreationResultForAdmin() throws Exception {
  when(service.recrear(17L)).thenReturn(Map.of("idfactura",17L));
  mvc().perform(post("/fec_factura/17/recrear").requestAttr("jwtUserId",1L).accept("application/json")).andExpect(status().isOk()).andExpect(jsonPath("$.idfactura").value(17));
 }
 @Test void jwtFilterRequiresWebTokenForRecreationUnderWarContext() throws Exception {
  var filter=new com.epmapat.erp_epmapat.seguridad.JwtAuthenticationFilter(mock(com.epmapat.erp_epmapat.seguridad.JwtService.class));
  var request=new org.springframework.mock.web.MockHttpServletRequest("POST","/erp/fec_factura/17/recrear");
  request.setContextPath("/erp");
  var response=new org.springframework.mock.web.MockHttpServletResponse();
  javax.servlet.FilterChain chain=mock(javax.servlet.FilterChain.class);
  filter.doFilter(request,response,chain);
  org.junit.jupiter.api.Assertions.assertEquals(401,response.getStatus());verifyNoInteractions(chain);
 }
}
