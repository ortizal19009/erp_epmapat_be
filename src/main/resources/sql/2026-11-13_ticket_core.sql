-- Aplicación manual en staging tras inventario y restauración verificable.
-- No se ejecuta al arrancar. No copia ni modifica reclamos históricos.
BEGIN;
CREATE SEQUENCE ticket_core_folio_seq;
CREATE TABLE ticket_core_permiso (
 usuario_id BIGINT PRIMARY KEY REFERENCES usuarios(idusuario),
 activo BOOLEAN NOT NULL DEFAULT false,
 lectura_global BOOLEAN NOT NULL DEFAULT false,
 supervisor BOOLEAN NOT NULL DEFAULT false,
 CHECK (NOT supervisor OR lectura_global)
);
CREATE TABLE ticket_core (
 id BIGSERIAL PRIMARY KEY,
 folio VARCHAR(32) NOT NULL UNIQUE,
 estado VARCHAR(32) NOT NULL CHECK (estado IN ('PENDIENTE_ASIGNACION','ASIGNADO','EN_ATENCION','EN_ESPERA','RESUELTO','CERRADO','CANCELADO','NO_PROCEDE')),
 version BIGINT NOT NULL DEFAULT 0,
 canal VARCHAR(32) NOT NULL,
 tipo_reclamo_id BIGINT NOT NULL REFERENCES tpreclamo(idtpreclamo),
 descripcion TEXT NOT NULL,
 solicitante VARCHAR(200) NOT NULL,
 direccion VARCHAR(500),
 responsable_usuario_id BIGINT REFERENCES usuarios(idusuario),
 creado_por BIGINT NOT NULL REFERENCES usuarios(idusuario),
 modificado_por BIGINT REFERENCES usuarios(idusuario),
 created_at TIMESTAMPTZ NOT NULL,
 updated_at TIMESTAMPTZ,
 resolved_at TIMESTAMPTZ,
 closed_at TIMESTAMPTZ,
 idempotency_key VARCHAR(128) NOT NULL,
 request_hash CHAR(64) NOT NULL,
 UNIQUE(creado_por,idempotency_key)
);
CREATE INDEX ix_ticket_core_fecha ON ticket_core(created_at DESC,id DESC);
CREATE INDEX ix_ticket_core_creador ON ticket_core(creado_por,created_at DESC,id DESC);
CREATE INDEX ix_ticket_core_responsable ON ticket_core(responsable_usuario_id,created_at DESC,id DESC);
CREATE TABLE ticket_core_evento (
 id BIGSERIAL PRIMARY KEY,
 ticket_id BIGINT NOT NULL REFERENCES ticket_core(id),
 tipo VARCHAR(32) NOT NULL,
 estado_anterior VARCHAR(32), estado_nuevo VARCHAR(32) NOT NULL,
 motivo TEXT NOT NULL, solucion TEXT,
 actor_usuario_id BIGINT NOT NULL REFERENCES usuarios(idusuario),
 ocurrido_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX ix_ticket_core_evento ON ticket_core_evento(ticket_id,id DESC);
CREATE TABLE ticket_core_asignacion (
 id BIGSERIAL PRIMARY KEY, ticket_id BIGINT NOT NULL REFERENCES ticket_core(id),
 responsable_usuario_id BIGINT NOT NULL REFERENCES usuarios(idusuario),
 asignado_por BIGINT NOT NULL REFERENCES usuarios(idusuario),
 inicio_at TIMESTAMPTZ NOT NULL, fin_at TIMESTAMPTZ, motivo TEXT NOT NULL,
 CHECK (fin_at IS NULL OR fin_at >= inicio_at)
);
CREATE INDEX ix_ticket_core_asignacion_historial ON ticket_core_asignacion(ticket_id,inicio_at DESC);
CREATE UNIQUE INDEX uq_ticket_core_asignacion_actual ON ticket_core_asignacion(ticket_id) WHERE fin_at IS NULL;
CREATE TABLE ticket_core_outbox (
 id BIGSERIAL PRIMARY KEY, ticket_id BIGINT NOT NULL REFERENCES ticket_core(id),
 tipo VARCHAR(32) NOT NULL, creado_at TIMESTAMPTZ NOT NULL,
 estado VARCHAR(16) NOT NULL DEFAULT 'PENDIENTE'
);
-- Inmutabilidad también en SQL: correcciones como nuevos eventos.
CREATE FUNCTION ticket_core_evento_inmutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 RAISE EXCEPTION 'El historial de tickets es inmutable';
END;
$$;
CREATE TRIGGER ticket_core_evento_no_update_delete BEFORE UPDATE OR DELETE ON ticket_core_evento
FOR EACH ROW EXECUTE FUNCTION ticket_core_evento_inmutable();
CREATE TRIGGER ticket_core_evento_no_truncate BEFORE TRUNCATE ON ticket_core_evento
FOR EACH STATEMENT EXECUTE FUNCTION ticket_core_evento_inmutable();
COMMIT;
