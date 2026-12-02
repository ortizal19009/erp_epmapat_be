package com.epmapat.erp_epmapat.tickets;

import javax.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name="erp.tickets.enabled", havingValue="true")
public class TicketAccess {
    private final JdbcTemplate jdbc;
    public record Actor(long id, boolean global, boolean supervisor) {}
    public record Option(long id, String nombre) {}
    public record Options(Actor actor, java.util.List<Option> tipos, java.util.List<Option> responsables) {}
    public Options options(HttpServletRequest request) {
        Actor actor=require(request);
        var types=jdbc.query("SELECT idtpreclamo,descripcion FROM tpreclamo ORDER BY descripcion,idtpreclamo",
            (rs,n)->new Option(rs.getLong(1),rs.getString(2)));
        java.util.List<Option> users=actor.supervisor() ? jdbc.query(
            "SELECT u.idusuario,coalesce(u.nomusu,u.alias,'Usuario ' || u.idusuario::text) FROM usuarios u JOIN ticket_core_permiso p ON p.usuario_id=u.idusuario WHERE u.estado=true AND p.activo=true ORDER BY 2,u.idusuario",
            (rs,n)->new Option(rs.getLong(1),rs.getString(2))) : java.util.List.of();
        return new Options(actor,types,users);
    }
    public Actor require(HttpServletRequest request) {
        Object id = request.getAttribute("jwtUserId");
        if (id == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Token WEB requerido");
        var rows = jdbc.query("SELECT p.usuario_id, p.lectura_global, p.supervisor FROM ticket_core_permiso p JOIN usuarios u ON u.idusuario=p.usuario_id WHERE p.usuario_id=? AND p.activo=true AND u.estado=true",
            (rs,n) -> new Actor(rs.getLong(1),rs.getBoolean(2),rs.getBoolean(3)), Long.valueOf(id.toString()));
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Sin permiso de tickets");
        return rows.get(0);
    }
}
