package com.epmapat.erp_epmapat.tickets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
/** Explicitly supplied disposable database only; never uses application properties. */
@EnabledIfSystemProperty(named="tickets.test.jdbcUrl",matches="jdbc:postgresql://127[.]0[.]0[.]1:55439/ticket_core_test")
class TicketCoreLocalPostgresTest {
 @Test void localPostgresCore() throws Exception {
  TicketCorePostgresTest.exercise(System.getProperty("tickets.test.jdbcUrl"),"ticket_test","");
 }
}
