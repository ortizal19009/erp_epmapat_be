# Modelo incremental propuesto

> Documento de diagn?stico/dise?o previo al desarrollo. Para el estado del n?cleo y las adaptaciones efectivamente implementadas, consultar [la entrega del n?cleo](04-entrega-nucleo.md).
Estado: diseño para revisión, no migración aprobada ni ejecutada. Complementa [el diagnóstico](00-diagnostico.md).

## Compatibilidad histórica

Conservar reclamos y tpreclamo, IDs y columnas DATE originales. Agregar atributos nuevos inicialmente opcionales; no reinterpretar referencia, departamento, estado o responsable textual. Nuevos tickets tendrán estado_ticket explícito y auditoría de servidor. Históricos sin hora conservarán precisión DATE_ONLY y no entrarán en métricas horarias.

Usar `Instant`/TIMESTAMPTZ en campos nuevos y UTC ISO-8601 en API; America/Guayaquil para calendarios. Folio por secuencia global y año institucional, índice único, sin exigir continuidad. No asignar hora ficticia a históricos. Resolver duplicidad Tpreclamo/TpReclamoM con pruebas de JSON y persistencia antes de retirar cualquiera.

## Relaciones propuestas

```mermaid
erDiagram
    RECLAMOS ||--o{ TICKET_EVENTO : registra
    RECLAMOS ||--o{ TICKET_ASIGNACION : conserva
    RECLAMOS ||--o{ TICKET_ACTUACION : contiene
    TICKET_ASIGNACION o|--o{ TICKET_ACTUACION : contextualiza
    TICKET_ACTUACION ||--o{ TICKET_COLABORADOR : participa
    TICKET_ACTUACION ||--o{ TICKET_MATERIAL : utiliza
    RECLAMOS ||--o{ TICKET_ADJUNTO : evidencia
    TICKET_ACTUACION o|--o{ TICKET_ADJUNTO : documenta
    RECLAMOS ||--o{ TICKET_SLA_CICLO : mide
    TICKET_SLA_CICLO ||--o{ TICKET_SOLUCION : conserva
    RECLAMOS ||--o{ TICKET_NOTIFICACION_OUTBOX : publica
    RECLAMOS o|--o{ TICKET_INTEGRACION_INBOX : origina
```

Categoría, canal, prioridad, reglas, calendarios y roles se añaden por catálogos versionados. Las FK a usuarios.idusuario, abonados.idabonado y tpreclamo.idtpreclamo son candidatas basadas en entidades; requieren validación del catálogo PostgreSQL. La FK departamental permanece sin destino hasta confirmación institucional. El diagrama no implica tablas ya existentes.

## Secuencia de migración y reversión

| Paso | Cambio previsto | Validación y reversión |
| --- | --- | --- |
| 0 | Inventario, backup y restauración aislada | Gate institucional; sin DDL |
| 1 | Adoptar migrador y baseline explícito | Comprobar historial; no baseline automático sobre producción |
| 2 | Columnas opcionales nuevas, secuencia, versión e índices de reclamos | Verificar tipos y unicidad; rollback de aplicación conserva columnas |
| 3 | Catálogos, permisos y membresías departamentales | Sin reglas SLA activas ni departamentos ficticios |
| 4 | Eventos, asignaciones y actuaciones; FK verificadas | Una asignación vigente por ticket mediante índice parcial; eventos en misma transacción |
| 5 | Colaboradores, materiales, adjuntos, soluciones, ciclos y outbox/inbox | Integridad entre ticket, asignación, actuación y adjunto; prohibir vínculos cruzados |
| 6 | Backfill por lotes con matriz aprobada | Conciliar IDs, conteos, valores originales y precisión; bitácora de lotes |
| 7 | Constraints adicionales y retiro coordinado de escrituras legacy | Solo tras migrar consumidores; no DROP de datos históricos |

No retirar tablas/eventos para revertir una versión de aplicación. Restaurar backup únicamente mediante procedimiento aprobado, considerando escrituras posteriores. Las rectificaciones se registran como eventos nuevos. Exclusividad de asignación, deduplicación externa e idempotencia requieren constraints además de validaciones Java.

## Invariantes del primer corte

- Ningún comando acepta usuario creador/modificador desde el cliente. Autorización por identidad WEB validada y alcance departamental en consulta y escritura.
- `@Version` y versión requerida para comandos; conflicto 409. Transición, evento y outbox se confirman juntos; ninguna llamada remota dentro de la transacción.
- PUT legacy no debe alterar tickets gobernados por workflow; coordinar convivencia antes de habilitar nuevos registros.
- Duraciones no negativas, fin posterior al inicio, cantidades positivas, sin intervalos de trabajo solapados según política aprobada.
- Reasignar no reinicia SLA; reapertura agrega ciclo. Primera respuesta requiere comunicación al ciudadano, no nota interna.
- Duplicados conservan cada reporte y enlazan al principal; no fusionan datos personales.

El SQL del plan original es referencia. No se entrega como migración Flyway utilizable mientras falten esquema real, baseline, catálogo departamental y gate de respaldo.
