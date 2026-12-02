-- Fase 0: ejecutar únicamente en el entorno de pruebas identificado.
-- No incluye textos, teléfonos, nombres ni credenciales.
BEGIN TRANSACTION READ ONLY;
SELECT version() AS postgres_version, current_database(), current_schema();
SELECT table_schema, table_name, column_name, data_type, is_nullable
FROM information_schema.columns
WHERE table_name IN ('reclamos','tpreclamo','usuarios','abonados','modulos','erpmodulos','usrxmodulos')
ORDER BY table_schema, table_name, ordinal_position;
SELECT n.nspname AS esquema, c.relname AS tabla, con.conname,
       pg_get_constraintdef(con.oid) AS definicion
FROM pg_constraint con
JOIN pg_class c ON c.oid = con.conrelid
JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE c.relname IN ('reclamos','tpreclamo','usuarios','abonados','modulos','usrxmodulos')
ORDER BY n.nspname, c.relname, con.conname;
SELECT schemaname, tablename, indexname, indexdef
FROM pg_indexes WHERE tablename IN ('reclamos','tpreclamo')
ORDER BY schemaname, tablename, indexname;
SELECT table_schema, table_name FROM information_schema.tables
WHERE table_name ILIKE '%depart%' OR table_name ILIKE '%unidad%'
   OR table_name IN ('flyway_schema_history','databasechangelog');
-- Ajustar search_path al esquema confirmado antes de las consultas siguientes.
SELECT count(*) AS total, count(*) FILTER (WHERE feccrea IS NULL) AS sin_fecha_creacion,
       count(*) FILTER (WHERE referencia IS NULL) AS sin_referencia,
       count(*) FILTER (WHERE idtpreclamo_tpreclamo IS NULL) AS sin_tipo
FROM reclamos;
SELECT estado, count(*) AS total FROM reclamos GROUP BY estado ORDER BY estado;
SELECT estadonotificacion, count(*) AS total FROM reclamos
GROUP BY estadonotificacion ORDER BY estadonotificacion;
SELECT count(*) AS tipos FROM tpreclamo;
ROLLBACK;
