# Habilitación para pruebas locales

Fecha: 2026-11-16. Entorno: PostgreSQL 18.2 en localhost:5432, base `ErpEpmapaT`, perfil Spring `local`.

## Acciones realizadas

- Respaldo de esquema completo en `target/tickets-habilitacion/esquema-antes.dump` y restauración satisfactoria en `ErpEpmapaT_tickets_verificacion`.
- Migración `2026-11-13_ticket_core.sql` aplicada primero al esquema restaurado y después a la base local.
- Permiso activo de supervisor con lectura global para el usuario existente ID 1, comprobado activo. Ningún otro usuario recibió permisos.
- `application-local.properties` habilita tickets por defecto; el valor general continúa desactivado para otros perfiles. `ERP_TICKETS_ENABLED` permite sobrescribirlo.
- Verificados cinco objetos de tabla del núcleo y dos triggers de inmutabilidad. Reclamos históricos antes y después: **56**. Tickets nuevos: **0**.

SHA-256 del respaldo de esquema: `EA53522E050BB8E2AA7D12D076B3448655C359DA4127E92DD1795A295FA89F97`.

Este respaldo contiene estructura, no datos. Su restauración verifica compatibilidad del DDL; no constituye un ensayo de recuperación completa de los 20 GB de la base. No se modificaron registros históricos ni se habilitó producción.

## Probar

Iniciar o reiniciar el backend con el perfil `local`, usando el arranque habitual. Al finalizar se detectó un proceso escuchando en el puerto 9080. Esta habilitación no inició la aplicación completa, que incluye procesos programados ajenos a tickets; reiniciar el proceso existente si fue iniciado antes del cambio de configuración.

Comprobación HTTP del proceso existente: `GET /api/v1/tickets` devolvió **404**. Por tanto, no se considera activa todavía la ruta en ese proceso; se requiere recompilar/reiniciar el backend con los cambios del núcleo y el perfil local. No se verificó una solicitud autenticada.

Obtener una sesión WEB normal del administrador (ID 1) y enviar su token como `Authorization: Bearer <token>`.

Primera consulta:

```http
GET http://localhost:9080/api/v1/tickets?page=0&size=20
Authorization: Bearer <token WEB>
Accept: application/json
```

Debe devolver 200 con una lista vacía si aún no se han creado tickets. Sin token responde 401; usuarios sin permiso explícito responden 403. Para crear y recorrer estados usar los ejemplos de [la entrega del núcleo](04-entrega-nucleo.md), con un ID de tipo existente y datos de prueba identificables como tales.

La interfaz Angular de tickets todavía no está implementada: las pruebas son por REST (Postman, curl u otro cliente). No repetir la migración: las tablas ya están creadas.

## Deshabilitar

Definir `ERP_TICKETS_ENABLED=false` y reiniciar. Para revocar únicamente acceso, un administrador de base puede establecer `activo=false` en `ticket_core_permiso` para el usuario correspondiente. Conservar tablas e historial.
