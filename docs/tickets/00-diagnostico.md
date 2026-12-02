# Tickets y Atención Ciudadana: diagnóstico de fase 0

> Documento de diagn?stico/dise?o previo al desarrollo. Para el estado del n?cleo y las adaptaciones efectivamente implementadas, consultar [la entrega del n?cleo](04-entrega-nucleo.md).
Fecha: 2026-11-13. Estado: inspección estática realizada; gate de fase 0 pendiente. Rama: `feat/tickets-diagnostico`, base `255d105`. No se modificó código ejecutable ni se accedió a datos de ciudadanos.

## Inventario y compatibilidad

| Componente | Evidencia local | Consecuencia |
| --- | --- | --- |
| Backend | `pom.xml`: Java 17, Spring Boot 2.7.18, WAR, JPA `javax.persistence` | Usar `javax`, no ejemplos de Spring Boot 3 / Jakarta |
| Validación y API | starter-validation, springdoc 1.7.0 | DTO con Bean Validation y contrato OpenAPI compatibles |
| Base | Driver PostgreSQL; `application.properties` declara `ddl-auto=none` | Las entidades no sustituyen migraciones |
| Migraciones | Sin dependencia Flyway en POM; SQL fechados en `src/main/resources/sql`; `AguaTramiteSchemaMigration` ejecuta SQL mediante ApplicationRunner | No asumir historial Flyway ni introducir un baseline automático |
| Frontend | Repositorio hermano `../erp_epmapat_fe`, Angular core declarado ^14.3.0, CLI ^14.2.13, TypeScript ^4.8.4 | Adaptar componentes y formularios al Angular existente; versiones declaradas, no verificación de runtime |
| Reportes | JasperReports 6.21.4, infraestructura `jasperReports`, JRXML en resources/reports | Reutilizar exportadores; falta aprobar plantilla y consultas de tickets |
| Identidad | `seguridad/JwtAuthenticationFilter` y `JwtService`: JWT WEB, atributo de solicitud `jwtUserId` | Reutilizar identidad validada del servidor; no asumir Principal de Spring Security |
| Protección actual | `requiresWebJwt` enumera rutas; no incluye `/reclamos`, `/tpreclamo` ni futuro `/api/v1/tickets` | Proteger explícitamente las nuevas rutas; no basta agregar anotaciones de rol |
| Usuarios | `modelo/administracion/Usuarios`: tabla usuarios, PK idusuario, estado, perfil y vínculo Personal | Referenciar IDs existentes, comprobar vigencia y permisos |
| Acceso | `Usrxmodulos` vincula usuarios con Erpmodulos; `WebAccessGuard` tiene privilegio administrativo por ID 1 | No equivale a los siete roles TICKET_* ni a alcance departamental |
| Departamentos | No se identificó entidad Departamento en la búsqueda de nombres/modelos revisados; RRHH tiene Cargos/Detcargo | Falta confirmar catálogo institucional y membresías N:M, sin inventar FK |
| Cuenta | `modelo/Abonados`: tabla abonados, PK idabonado y relación Clientes | Candidato para cuenta; validar semántica de número de cuenta y búsqueda antes de adoptar |
| Respaldo | BackupService invoca pg_dump; BackupController ofrece POST /api/backup; el servicio también notifica por Telegram | Existencia de código no prueba respaldo restaurable. No se invocó para evitar operar un entorno sin identificar y enviar notificaciones |

La revisión del CRUD backend confirma los hallazgos de [EstadoModuloReclamos.md](../EstadoModuloReclamos.md): PUT copia campos y auditoría, DELETE compara Optional con null, dos entidades mapean tpreclamo y servicios tienen métodos sin implementación real.

## Consumidores y discrepancias con el plan

Se localizaron `servicios/reclamos.service.ts`, `componentes/reclamos/{listar-reclamos,add-reclamos,modificar-reclamos}`, dos servicios de tipos (`tpreclamo.service.ts`, `tp-reclamo.service.ts`) y componentes del catálogo. El servicio usa `environment.API_URL` y los endpoints antiguos. El listado aplica filtro en cliente y permite eliminar. No se ejecutó el frontend ni se inspeccionaron consumidores fuera de estos repositorios.

El formulario de modificación define estados: 0 Inactivo, 1 Activo, 2 Asignado, 3 Contestado, 4 Calificado, 5 Terminado. Son etiquetas observadas en UI, no un mapeo histórico aprobado. No convertir automáticamente Activo en REGISTRADO ni Terminado en CERRADO.

`departamento` aparece con placeholder «Número departamento», junto a piso/dirección. Debe conservarse como dato de ubicación; no migrarlo a departamento responsable institucional. `referencia` sigue sin semántica confirmada.

`estadonotificacion` muestra 1 Satisfactorio y repite valor 2 para No resuelto, No conforme y Otros. No se puede reconstruir cuál de estas tres opciones eligió el usuario únicamente desde ese valor. El alta inicializa estado 1 y estado de notificación 0; exige en su FormGroup incluso datos de respuesta y terminación. El nuevo alta debe separar registro de atención posterior.

El documento propone Flyway, pero no se encontró configurado en este POM. La adopción exige decidir alcance y baseline después del inventario real. No se preparó una migración ejecutable con FK departamental ficticia.

## ER actual observado en JPA

```mermaid
erDiagram
    TPRECLAMO ||--o{ RECLAMOS : idtpreclamo_tpreclamo
    MODULOS ||--o{ RECLAMOS : idmodulo_modulos
    USUARIOS ||--o{ USRXMODULOS : idusuario_usuarios
    ERPMODULOS ||--o{ USRXMODULOS : iderpmodulo_erpmodulos
    CLIENTES ||--o{ ABONADOS : idresponsable
```

Es un diagrama de relaciones declaradas, no una certificación de constraints en PostgreSQL. `Modulos` y `Erpmodulos` son modelos distintos. No hay vínculo JPA declarado de Reclamos a Usuarios, Abonados o departamento institucional.

## Datos existentes y decisiones abiertas

No se conoce cantidad de reclamos, esquema efectivo, constraints, versión PostgreSQL, distribución de estados, nulos, consumidores externos, zona de timestamps ni precisión histórica. No se inspeccionó el Excel «Atención a usuarios 2026», que no está adjunto a esta entrega. Ningún dato de esos puntos se supone confirmado.

Antes de fase 1 se requiere:

1. Identificar staging y esquema objetivo; ejecutar el inventario SQL adjunto con una cuenta de lectura y entregar resultados agregados sin PII.
2. Entregar evidencia del backup: entorno/origen, fecha, hash, versión pg_dump, restauración aislada, conteos y constraints conciliados, responsable y resultado. El ensayo no debe enviar notificaciones ni apuntar a producción.
3. Aprobar inventario y catálogo departamental, relación con usuarios, roles y alcance por fila. Definir cuenta/abonado y significado de referencia.
4. Aprobar matriz de estados antiguos/nuevos y tratamiento de fechas DATE_ONLY; definir bloqueo coordinado de PUT/DELETE antiguos para tickets nuevos.
5. Decidir migrador y estrategia de baseline, luego preparar DDL reversible y validarlo en PostgreSQL de pruebas.
6. Aprobar SLA, calendarios, categorías, evidencias, cierre/reapertura y tratamiento de datos. Los tiempos de ejemplo no quedan habilitados.

## Entrega y validación

Se entrega diagnóstico, modelo propuesto, contrato preliminar del primer corte e inventario SQL de solo lectura. Se conservará la especificación suministrada en esta carpeta como referencia. No hay endpoints nuevos implementados, migraciones aplicadas, backfill, llamadas OpenWA ni cambios de permisos.

La validación de esta entrega es documental (rutas, evidencia de código, sintaxis del contrato y naturaleza de solo lectura del inventario). P01–P20 siguen pendientes; no se declaran aprobados. No se arrancó Spring porque existen migraciones al inicio y no se ha identificado un entorno seguro de pruebas.

Rollback de esta entrega: retirar los documentos de esta rama; no hay cambio de aplicación o base que revertir. Los cambios de otros módulos presentes en el workspace no pertenecen a esta entrega.
