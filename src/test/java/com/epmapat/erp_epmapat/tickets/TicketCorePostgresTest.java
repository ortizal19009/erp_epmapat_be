package com.epmapat.erp_epmapat.tickets;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
@Testcontainers(disabledWithoutDocker=true)
class TicketCorePostgresTest {
 @Container static final PostgreSQLContainer<?> pg=new PostgreSQLContainer<>("postgres:16-alpine");
 @Test void idempotencyWorkflowAndHistory() throws Exception { exercise(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword()); }
 static void exercise(String url,String user,String password) throws Exception {
  var source=new DriverManagerDataSource(url,user,password);
  String schema="ticket_test_"+java.util.UUID.randomUUID().toString().replace("-","");
  new JdbcTemplate(source).execute("CREATE SCHEMA "+schema);
  source.setUrl(url+"?currentSchema="+schema);
  var jdbc=new JdbcTemplate(source);
  jdbc.execute("CREATE TABLE usuarios(idusuario bigint PRIMARY KEY,estado boolean); CREATE TABLE tpreclamo(idtpreclamo bigint PRIMARY KEY); INSERT INTO usuarios VALUES(1,true),(2,true); INSERT INTO tpreclamo VALUES(1)");
  try(var input=new ClassPathResource("sql/2026-11-13_ticket_core.sql").getInputStream()) {jdbc.execute(new String(input.readAllBytes(),StandardCharsets.UTF_8));}
  jdbc.update("INSERT INTO ticket_core_permiso VALUES (1,true,true,true),(2,true,false,false)");
  var tx=new TransactionTemplate(new DataSourceTransactionManager(source)); var service=new TicketService(jdbc,new ObjectMapper());
  var actor=new TicketAccess.Actor(1,true,true); var own=new TicketAccess.Actor(2,false,false);
  var body=new TicketDtos.Create("PRESENCIAL",1L,"Fuga","Ciudadano sintetico",null);
  var created=tx.execute(s->service.create(body,"test-1",own));
  var replay=tx.execute(s->service.create(body,"test-1",own));
  assertTrue(replay.replay()); assertEquals(created.ticket().id(),replay.ticket().id());
  var different=new TicketDtos.Create("TELEFONO",1L,"Otro","Sintetico",null);
  assertThrows(ResponseStatusException.class,()->tx.execute(s->service.create(different,"test-1",own)));
  long id=created.ticket().id();
  tx.execute(s->service.assign(id,new TicketDtos.Assignment(0L,2L,"Inicial"),actor));
  tx.execute(s->service.transition(id,new TicketDtos.Transition(1L,"EN_ATENCION","Inicio",null),actor));
  tx.execute(s->service.transition(id,new TicketDtos.Transition(2L,"RESUELTO","Reparacion","Acople reemplazado"),actor));
  tx.execute(s->service.transition(id,new TicketDtos.Transition(3L,"CERRADO","Validacion",null),actor));
  tx.execute(s->service.transition(id,new TicketDtos.Transition(4L,"EN_ATENCION","Reincidencia",null),actor));
  assertNull(service.get(id,own).resolvedAt()); assertNull(service.get(id,own).closedAt());
  assertEquals(6,service.history(id,0,100,own).size());
  assertEquals(6,jdbc.queryForObject("SELECT count(*) FROM ticket_core_outbox",Integer.class));
  assertThrows(DataAccessException.class,()->jdbc.update("DELETE FROM ticket_core_evento WHERE ticket_id=?",id));
  assertEquals(6,service.history(id,0,100,own).size());
  assertThrows(ResponseStatusException.class,()->service.get(id,new TicketAccess.Actor(99,false,false)));
  assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM ticket_core",Integer.class));
  // A failed event/outbox must roll back the business state as well.
  jdbc.execute("CREATE FUNCTION test_reject_outbox() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'synthetic failure'; END; $$; CREATE TRIGGER test_reject BEFORE INSERT ON ticket_core_outbox FOR EACH ROW EXECUTE FUNCTION test_reject_outbox()");
  assertThrows(DataAccessException.class,()->tx.execute(s->service.transition(id,new TicketDtos.Transition(5L,"CANCELADO","Prueba rollback",null),actor)));
  assertEquals(5,service.get(id,own).version()); assertEquals("EN_ATENCION",service.get(id,own).estado());
  jdbc.execute("DROP TRIGGER test_reject ON ticket_core_outbox; DROP FUNCTION test_reject_outbox()");
  var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
  try {
   var start=new java.util.concurrent.CountDownLatch(1);
   java.util.concurrent.Callable<TicketDtos.Created> create=()->{start.await();return tx.execute(s->service.create(body,"concurrent",own));};
   var first=pool.submit(create); var second=pool.submit(create); start.countDown();
   assertEquals(first.get().ticket().id(),second.get().ticket().id());
   assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM ticket_core",Integer.class));
   var assignStart=new java.util.concurrent.CountDownLatch(1);
   java.util.concurrent.Callable<Boolean> assign=()->{assignStart.await();try {tx.execute(s->service.assign(id,new TicketDtos.Assignment(5L,2L,"Concurrente"),actor));return true;}catch(ResponseStatusException ex){assertEquals(409,ex.getRawStatusCode());return false;}};
   var a=pool.submit(assign);var b=pool.submit(assign);assignStart.countDown();
   assertNotEquals(a.get(),b.get());
   assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM ticket_core_asignacion WHERE ticket_id=? AND fin_at IS NULL",Integer.class,id));
  } finally {pool.shutdownNow();}

 }
}
