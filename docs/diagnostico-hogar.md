# Diagnóstico de Hogar 0.3.98

En **Ajustes → Ayuda y diagnóstico → Diagnóstico** se puede desactivar o exportar el registro. Las horas terminadas en Z corresponden a UTC. Al interpretar un informe comprueba la versión y sigue los eventos en orden. Una búsqueda DNS-SD sin resultados solo describe el descubrimiento local.

| Operación | Evidencia local | Límite |
| --- | --- | --- |
| Conectividad | Cambio o pérdida de red en primer plano, interrupción y recuperación de la suscripción de estados | La pausa intencionada de la suscripción al cambiar de pantalla no se considera caída |
| Inicio | Si falla la carga, prueba independiente de la API. Se distingue entre dashboard_snapshot_failed y dashboard_api_unreachable. dashboard_restored indica recuperación | Un fallo desde un teléfono no demuestra que Core se haya detenido |
| Matter nuevo | Inicio, estado numérico de Google Play si existe, red preparada, confirmación y fin o cancelación | Solo Android 8.1 o posterior con servicios compatibles. No se puede observar cada paso interno del asistente |
| Matter compartido | Inicio, confirmación o fallo, intento simultáneo rechazado | Requiere una ventana de uso compartido abierta y que el equipo ya esté conectado |
| Emparejamiento | Rechazo, autenticación WebSocket, DNS, TLS, desconexión de socket, espera agotada o fallo no clasificado | Un rechazo genérico no detalla los motivos internos de Matter Server |
| Zigbee y Bluetooth | Inicio y apertura de emparejamiento Zigbee, errores de consulta de compatibilidad y descubrimiento | Abrir la ventana no confirma que se haya unido un accesorio |
| Otros flujos | Fallos de comando rápido, tareas del editor, eventos de zona o cercanía, lectura y escritura NFC, canal de llamadas y notificaciones, permisos y sesión de audio | No se registra el contenido de las órdenes, audio o lecturas continuas |
| Cierre del proceso | Historial de motivos y códigos de salida si Android lo facilita | Una terminación brusca puede dejar el último intento sin resultado |

La versión distribuida sin DSN no envía estos registros a Sentry. Con DSN y consentimiento, solo se envían categorías técnicas agregadas por tipo de fallo y metadatos de versión, con limitación de frecuencia. No se adjunta el diario local. Los nuevos diagnósticos de emparejamiento no incluyen el código de configuración, la IP, la identidad de la casa ni mensajes de excepción.

## Alta de una bombilla Thread

En el móvil abre **+ → Matter → Dispositivo nuevo o restablecido** y sigue el asistente de Android cerca de la bombilla con Bluetooth activo, la red de casa accesible y un router de borde Thread. Si el dispositivo ya está en otra plataforma, elige **Ya está en otra plataforma** e introduce el código generado al compartirlo. No repitas el alta sin comprobar antes la lista de dispositivos.

Consulta las guías de [Matter de Home Assistant](https://www.home-assistant.io/integrations/matter/) y [servicios de Google Play](https://developers.google.com/android/reference/com/google/android/gms/common/api/CommonStatusCodes).
