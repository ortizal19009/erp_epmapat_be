package com.epmapat.erp_epmapat.tickets;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import static com.epmapat.erp_epmapat.tickets.TicketDtos.*;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name="erp.tickets.enabled", havingValue="true")
public class TicketService {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private static Instant instant(java.sql.ResultSet rs, String col) throws java.sql.SQLException {
        Timestamp ts=rs.getTimestamp(col); return ts==null?null:ts.toInstant();
    }
    private static final RowMapper<Ticket> MAPPER=(rs,n)->new Ticket(rs.getLong("id"),rs.getString("folio"),rs.getString("estado"),rs.getLong("version"),rs.getString("canal"),rs.getLong("tipo_reclamo_id"),rs.getString("descripcion"),rs.getString("solicitante"),rs.getString("direccion"),rs.getObject("responsable_usuario_id",Long.class),rs.getLong("creado_por"),instant(rs,"created_at"),instant(rs,"resolved_at"),instant(rs,"closed_at"));
    @Transactional
    public Created create(Create req, String key, TicketAccess.Actor actor) {
        if(key==null || key.isBlank() || key.length()>128) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Idempotency-Key requerido (maximo 128)");
        String hash;
        try { hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.writeValueAsString(req).getBytes(StandardCharsets.UTF_8))); }
        catch(Exception e) { throw new IllegalStateException("No se pudo calcular idempotencia",e); }
        // Serialize identical keys across processes; unique constraint is the final safeguard.
        jdbc.execute("SET LOCAL lock_timeout = '5s'");
        jdbc.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?,0))",Object.class,actor.id()+":"+key);
        var previous=jdbc.query("SELECT * FROM ticket_core WHERE creado_por=? AND idempotency_key=?",MAPPER,actor.id(),key);
        if(!previous.isEmpty()) {
            String saved=jdbc.queryForObject("SELECT request_hash FROM ticket_core WHERE id=?",String.class,previous.get(0).id());
            if(!hash.equals(saved)) throw new ResponseStatusException(HttpStatus.CONFLICT,"Clave reutilizada con datos diferentes");
            return new Created(previous.get(0),true);
        }
        Integer types=jdbc.queryForObject("SELECT count(*) FROM tpreclamo WHERE idtpreclamo=?",Integer.class,req.tipoReclamoId());
        if(types==null || types==0) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Tipo de reclamo inexistente");
        long sequence=jdbc.queryForObject("SELECT nextval('ticket_core_folio_seq')",Long.class);
        Instant now=Instant.now();
        String folio="AT-"+now.atZone(ZoneId.of("America/Guayaquil")).getYear()+"-"+String.format(java.util.Locale.ROOT,"%06d",sequence);
        Long id=jdbc.queryForObject("INSERT INTO ticket_core(folio,estado,canal,tipo_reclamo_id,descripcion,solicitante,direccion,creado_por,created_at,idempotency_key,request_hash) VALUES (?,'PENDIENTE_ASIGNACION',?,?,?,?,?,?,?,?,?) RETURNING id",Long.class,
            folio,req.canal().trim(),req.tipoReclamoId(),req.descripcion().trim(),req.solicitante().trim(),req.direccion(),actor.id(),Timestamp.from(now),key,hash);
        event(id,"CREAR",null,"PENDIENTE_ASIGNACION","Registro inicial",null,actor.id(),now);
        return new Created(get(id,actor),false);
    }
    public Ticket get(long id, TicketAccess.Actor actor) {
        var rows=jdbc.query("SELECT * FROM ticket_core WHERE id=? AND (creado_por=? OR responsable_usuario_id=? OR ?)",MAPPER,id,actor.id(),actor.id(),actor.global());
        if(rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Ticket no encontrado");
        return rows.get(0);
    }
    public List<Ticket> list(int page,int size,TicketAccess.Actor actor) {
        if(page<0 || page>100000 || size<1 || size>100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Paginacion invalida (size 1..100)");
        return jdbc.query("SELECT * FROM ticket_core WHERE creado_por=? OR responsable_usuario_id=? OR ? ORDER BY created_at DESC,id DESC LIMIT ? OFFSET ?",MAPPER,actor.id(),actor.id(),actor.global(),size,(long)page*size);
    }
    public List<Event> history(long id,int page,int size,TicketAccess.Actor actor) {
        get(id,actor);
        if(page<0 || page>100000 || size<1 || size>100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Paginacion invalida");
        return jdbc.query("SELECT * FROM ticket_core_evento WHERE ticket_id=? ORDER BY id DESC LIMIT ? OFFSET ?",
            (rs,n)->new Event(rs.getLong("id"),rs.getString("tipo"),rs.getString("estado_anterior"),rs.getString("estado_nuevo"),rs.getString("motivo"),rs.getString("solucion"),rs.getLong("actor_usuario_id"),instant(rs,"ocurrido_at")),id,size,(long)page*size);
    }
    @Transactional
    public Ticket assign(long id,Assignment req,TicketAccess.Actor actor) {
        Ticket ticket=get(id,actor);
        if(!actor.supervisor()) throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Requiere permiso supervisor");
        if(!java.util.Set.of("PENDIENTE_ASIGNACION","ASIGNADO","EN_ATENCION").contains(ticket.estado())) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Estado no asignable");
        Integer active=jdbc.queryForObject("SELECT count(*) FROM usuarios u JOIN ticket_core_permiso p ON p.usuario_id=u.idusuario WHERE u.idusuario=? AND u.estado=true AND p.activo=true",Integer.class,req.responsableUsuarioId());
        if(active==null || active==0) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Responsable sin acceso activo");
        Instant now=Instant.now();
        int updated=jdbc.update("UPDATE ticket_core SET responsable_usuario_id=?,estado='ASIGNADO',version=version+1,modificado_por=?,updated_at=? WHERE id=? AND version=?",req.responsableUsuarioId(),actor.id(),Timestamp.from(now),id,req.version());
        if(updated!=1) throw new ResponseStatusException(HttpStatus.CONFLICT,"Version desactualizada");
        jdbc.update("UPDATE ticket_core_asignacion SET fin_at=? WHERE ticket_id=? AND fin_at IS NULL",Timestamp.from(now),id);
        jdbc.update("INSERT INTO ticket_core_asignacion(ticket_id,responsable_usuario_id,asignado_por,inicio_at,motivo) VALUES (?,?,?,?,?)",id,req.responsableUsuarioId(),actor.id(),Timestamp.from(now),req.motivo());
        event(id,"ASIGNAR",ticket.estado(),"ASIGNADO",req.motivo(),null,actor.id(),now);
        return get(id,actor);
    }
    @Transactional
    public Ticket transition(long id,Transition req,TicketAccess.Actor actor) {
        Ticket ticket=get(id,actor);
        if(!actor.supervisor()) throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Requiere permiso supervisor");
        if(ticket.version()!=req.version()) throw new ResponseStatusException(HttpStatus.CONFLICT,"Version desactualizada");
        TicketWorkflow.validate(ticket.estado(),req.estado(),req.motivo());
        if("RESUELTO".equals(req.estado()) && (req.solucion()==null || req.solucion().isBlank())) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Solucion obligatoria");
        Instant now=Instant.now();
        int updated=jdbc.update("UPDATE ticket_core SET estado=?,version=version+1,modificado_por=?,updated_at=?,resolved_at=CASE WHEN ?='RESUELTO' THEN ? WHEN ?='EN_ATENCION' THEN NULL ELSE resolved_at END,closed_at=CASE WHEN ?='CERRADO' THEN ? WHEN ?='EN_ATENCION' THEN NULL ELSE closed_at END WHERE id=? AND version=?",
            req.estado(),actor.id(),Timestamp.from(now),req.estado(),Timestamp.from(now),req.estado(),req.estado(),Timestamp.from(now),req.estado(),id,req.version());
        if(updated!=1) throw new ResponseStatusException(HttpStatus.CONFLICT,"Ticket modificado por otro usuario");
        event(id,"TRANSICION",ticket.estado(),req.estado(),req.motivo(),req.solucion(),actor.id(),now);
        return get(id,actor);
    }
    private void event(long id,String type,String from,String to,String reason,String solution,long actor,Instant now) {
        jdbc.update("INSERT INTO ticket_core_outbox(ticket_id,tipo,creado_at) VALUES (?,?,?)",id,type,Timestamp.from(now));
        jdbc.update("INSERT INTO ticket_core_evento(ticket_id,tipo,estado_anterior,estado_nuevo,motivo,solucion,actor_usuario_id,ocurrido_at) VALUES (?,?,?,?,?,?,?,?)",id,type,from,to,reason,solution,actor,Timestamp.from(now));
    }
}
