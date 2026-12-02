# Entrega del núcleo backend

Estado: implementado en código, desactivado por defecto. No desplegado ni habilitado en producción. Fecha: 2026-11-13.

## Funciones incluidas

| Método y ruta | Comportamiento |
| --- | --- |
| POST `/api/v1/tickets` | Crear con folio anual institucional y secuencia global; `Idempotency-Key` obligatoria por actor; repetición devuelve mismo ticket y payload diferente responde 409 |
| GET `/api/v1/tickets?page=0&size=20` | Página de tickets creados/asignados al actor o todos con permiso global; máximo 100; orden por fecha/ID descendente |
| GET `/api/v1/tickets/{id}` | Detalle autorizado; 404 si no es visible |
| POST `/api/v1/tickets/{id}/asignaciones` | Supervisor asigna usuario activo con permiso; versión y motivo; conserva historial de responsables |
| POST `/api/v1/tickets/{id}/transiciones` | Supervisor inicia, espera, reanuda, resuelve, cierra, cancela o reabre según estado; versión y motivo; solución obligatoria al resolver |
| GET `/api/v1/tickets/{id}/historial?page=0&size=20` | Eventos inmutables paginados con autor, estados, motivo y solución |

Todos requieren JWT WEB válido y permiso activo en `ticket_core_permiso`. No se otorga acceso automático al usuario 1. Operadores solo consultan lo creado/asignado; supervisores explícitos tienen alcance global en este primer corte. No es todavía el RBAC departamental del plan completo. Los técnicos no ejecutan transiciones autónomas en esta entrega.

Cada escritura de ticket, evento y outbox participa en la misma transacción Spring. Se utiliza actualización condicional por versión (409 si cambió); no hay cambios arbitrarios mediante PUT ni eliminación. La idempotencia utiliza bloqueo transaccional PostgreSQL y constraint único. Reabrir limpia fechas vigentes de resolución/cierre, conservando eventos previos y soluciones. El historial tiene triggers contra UPDATE/DELETE/TRUNCATE para el usuario de aplicación ordinario; un administrador de base con privilegios de DDL puede modificar esa protección.

## Adaptaciones y límites explícitos

El núcleo usa `ticket_core` y tablas auxiliares nuevas, sin insertar en `reclamos`. Esta adaptación evita depender de restricciones históricas todavía no inventariadas y que el CRUD legacy pueda leer/modificar/borrar tickets nuevos. No es aún la migración incremental preferida de reclamos: la coexistencia y eventual vinculación/backfill deben aprobarse tras el inventario. Los folios nuevos y el catálogo `tpreclamo` se conservan en el ERP existente.

Se usa JdbcTemplate con parámetros y transacciones, disponible en el stack actual, para mantener las entidades JPA históricas sin cambios. El control de versión se hace mediante `UPDATE ... WHERE version=?`, no `@Version`. La FK de tipo reutiliza `tpreclamo`; las FK de usuario reutilizan `usuarios`. Deben comprobarse contra el esquema real antes de ejecutar el SQL.

No incluye Angular nuevo, cuenta/abonado, categorías jerárquicas, departamentos, reglas automáticas, SLA, actuaciones técnicas completas, adjuntos, dashboard, reportes o integración OpenWA. El outbox solo registra intención de evento y no tiene dispatcher, destinatarios ni envíos. No habilitar métricas SLA ni confundir este corte con las fases posteriores.

## Ejemplos JSON

Crear, con `Authorization: Bearer <token WEB>` e `Idempotency-Key: prueba-nucleo-001`:

```json
{"canal":"PRESENCIAL","tipoReclamoId":1,"descripcion":"Fuga en vía pública","solicitante":"Persona de prueba","direccion":"Sector de prueba"}
```

Asignar (usar versión vigente):

```json
{"version":0,"responsableUsuarioId":47,"motivo":"Inspección inicial"}
```

Iniciar, resolver y cerrar son solicitudes separadas a transiciones, usando la versión devuelta por la solicitud anterior:

```json
{"version":1,"estado":"EN_ATENCION","motivo":"Inicio de atención"}
```

```json
{"version":2,"estado":"RESUELTO","motivo":"Trabajo completado","solucion":"Se reparó la fuga"}
```

```json
{"version":3,"estado":"CERRADO","motivo":"Solución validada por supervisión"}
```

Los IDs de estos ejemplos son ilustrativos; usar únicamente usuarios y tipos verificados del entorno de pruebas. Auditoría y fechas se obtienen del servidor.

## Despliegue de prueba y reversión

1. Completar el gate del diagnóstico: esquema/PK reales, backup restaurado y autorización del entorno. El SQL no se ejecuta al arrancar.
2. Aplicar una sola vez [2026-11-13_ticket_core.sql](../../src/main/resources/sql/2026-11-13_ticket_core.sql) en staging con un usuario de migración. El script es transaccional y no es idempotente; si ya se aplicó, no repetir. Verificar que no existan objetos homónimos.
3. Un administrador de base debe registrar permisos explícitos para IDs verificados en `ticket_core_permiso`. No hay grants automáticos ni endpoint de administración en este corte. Supervisor requiere lectura_global=true por constraint. Revocar con activo=false.
4. Configurar `ERP_TICKETS_ENABLED=true` solo en staging. Usar cuenta de aplicación sin privilegios de DDL para preservar triggers.
5. Ejecutar pruebas PostgreSQL, flujo HTTP y concurrencia con datos sintéticos. Confirmar rollback completo si falla evento/outbox y protección de tickets ajenos. No activar producción sin estas evidencias.
6. Para revertir, desactivar `ERP_TICKETS_ENABLED` y reiniciar la aplicación. Conservar las tablas y eventos, sin DROP ni pérdida de registros. Como no hay modificación del CRUD histórico, los consumidores existentes siguen con sus rutas originales.

## Validación

Pruebas unitarias y MockMvc verifican rechazo de estados inválidos, motivo vacío, paginación fuera de límites, clave faltante, versión antigua, solución faltante, entrada inválida y acceso prohibido. Se incluyen pruebas de JWT en contexto WAR y de desactivación por defecto. Se ejecutan también pruebas existentes del filtro JWT.

La prueba `TicketCorePostgresTest` crea una base sintética con Testcontainers y comprueba migración, repetición idempotente, asignación, resolución/cierre/reapertura, historial y outbox. En este equipo Docker no tiene motor disponible, por lo que esta prueba se omite; no se declara validación PostgreSQL aprobada ni E2E. El comando de verificación y los conteos definitivos se registran al finalizar la ejecución.

```powershell
mvn -q '-Dtest=TicketCoreTest,TicketApiTest,TicketSecurityTest,TicketCorePostgresTest,ThLeaveJwtFilterTest,JwtAuditIdentityTest' test
```


Comando ejecutado para la variante PostgreSQL local:

```powershell
mvn -q '-Dtest=TicketCoreTest,TicketApiTest,TicketSecurityTest,TicketCoreLocalPostgresTest,ThLeaveJwtFilterTest,JwtAuditIdentityTest' '-Dtickets.test.jdbcUrl=jdbc:postgresql://127.0.0.1:55439/ticket_core_test' test
```

La variante local solo se habilita con esa URL de prueba expl?cita, con una base desechable inicializada por separado y usuario sint?tico `ticket_test`. Los reportes de la ejecuci?n est?n en `target/surefire-reports`; el log local en `target/tickets-local-tests.log`. Permanecen archivos temporales de prueba bajo `target`, sin datos del ERP.
