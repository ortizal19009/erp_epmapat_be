package com.epmapat.erp_epmapat.servicio;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.Map;
import java.util.Optional;
import com.epmapat.erp_epmapat.modelo.Fec_factura;
import com.epmapat.erp_epmapat.repositorio.Fec_facturaR;
import org.springframework.web.server.ResponseStatusException;

class FecFacturaRecreacionTest {
 final Fec_facturaR repo=mock(Fec_facturaR.class);
 final Fec_facturaService generator=mock(Fec_facturaService.class);
 final FecFacturaLogService logs=mock(FecFacturaLogService.class);
 final FecFacturaRecreacionService service=new FecFacturaRecreacionService(repo,generator,logs);
 private Fec_factura factura(String estado) {
  var f=new Fec_factura();f.setIdfactura(17L);f.setEstado(estado);
  when(repo.findForRecreacion(17L)).thenReturn(Optional.of(f));return f;
 }
 @Test void preservesTheHeaderAndReturnsTheRebuiltInvoice() {
  var original=factura("E");when(repo.findById(17L)).thenReturn(Optional.of(original));
  when(generator.generarFecFactura(17L)).thenReturn(Map.of("idfactura",17L,"estado","I"));
  var result=service.recrear(17L);assertSame(original,result.get("factura"));
  var order=inOrder(repo,generator,logs);order.verify(repo).findForRecreacion(17L);order.verify(generator).generarFecFactura(17L);order.verify(logs).registrar(eq(17L),eq("I"),contains("E"));
  verify(repo,never()).deleteById(anyLong());verify(generator,never()).delete(anyLong());
 }
 @Test void authorizedOrProcessingInvoicesCannotBeRecreated() {
  for(String state: new String[]{"A","O","X","P"}) {
   factura(state);var ex=assertThrows(ResponseStatusException.class,()->service.recrear(17L));assertEquals(409,ex.getRawStatusCode());
  }
  verifyNoInteractions(generator,logs);
 }
 @Test void authorizedXmlIsProtectedEvenIfTheStateIsWrong() {
  factura("E").setXmlautorizado("<autorizacion/>");
  assertEquals(409,assertThrows(ResponseStatusException.class,()->service.recrear(17L)).getRawStatusCode());verifyNoInteractions(generator,logs);
 }
 @Test void authorizationDateIsAlsoProtected() {
  factura("E").setFechaAutorizacion(java.time.LocalDateTime.now());
  assertEquals(409,assertThrows(ResponseStatusException.class,()->service.recrear(17L)).getRawStatusCode());verifyNoInteractions(generator,logs);
 }
 @Test void missingInvoiceIsNotCreatedImplicitly() {
  when(repo.findForRecreacion(17L)).thenReturn(Optional.empty());
  assertEquals(404,assertThrows(ResponseStatusException.class,()->service.recrear(17L)).getRawStatusCode());verifyNoInteractions(generator,logs);
 }
 @Test void missingSourceDataDoesNotReportSuccess() {
  factura("E");when(generator.generarFecFactura(17L)).thenReturn(Map.of("message","No se encontro el numero de factura"));
  assertEquals(422,assertThrows(ResponseStatusException.class,()->service.recrear(17L)).getRawStatusCode());verifyNoInteractions(logs);
 }
 @Test void generationErrorsPropagateAndNeverDeleteTheHeader() {
  factura("E");when(generator.generarFecFactura(17L)).thenThrow(new IllegalStateException("synthetic failure"));
  assertThrows(IllegalStateException.class,()->service.recrear(17L));verifyNoInteractions(logs);verify(repo,never()).deleteById(anyLong());
 }
}
