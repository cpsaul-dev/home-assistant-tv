# Ajustes de Hogar 0.4.34 y diagnóstico de Casa Server 0.2.33

Revisión de la guía 0.3.79 frente a SettingsGroup, HomeActivity.showSettings y showSettingsGroup. El objetivo es que cada tarea tenga una entrada reconocible y que al volver con el mando se respete la sección elegida. NordicPanel.settingsLayout usa los colores actuales, título de 25 sp, opciones de 15 sp, objetivo táctil mínimo de 48 dp y margen vertical de 16 dp en el panel central. Los textos largos conservan su alto variable.

## Recorrido por el código

| Entrada | Opciones y destinos | Cuándo se ofrece |
| --- | --- | --- |
| Actualizaciones | Resumen, detalle, instalación y reinicio en UpdatesPanel. El indicador de pendientes puede tomar el foco al entrar por primera vez. | Administrador |
| Pantalla de inicio | Fondo, habitaciones (crear, editar y eliminar), categorías (editar y crear), tarjetas ocultas. Accesos rápidos agrupa mosaicos, controles, accesos directos y widget. | Accesos rápidos solo en teléfono. Las funciones dependen del sistema. |
| Pantalla de inicio en TV | Sensores del panel, escenas y automatizaciones favoritas, panel y avisos de TV. | Cliente TV |
| Dispositivos | Mis dispositivos (registro, edición, baja), integraciones (estado, alta, Ring, alarma y Matter según disponibilidad), detectar Thread y Zigbee. | Las operaciones de registro requieren servidor. Detectar hardware busca coordinadores, no servidores de Home Assistant. |
| Avisos | Avisos de Home Assistant (estado, conexión directa, ntfy, Firebase, sonido de Ring y desactivación según configuración), batería y ventilación (temporadas, hora, ubicación y alarmas). | Teléfono. En tablet solo ventilación. No aparece en TV. |
| Móvil y permisos | Este móvil en Home Assistant (presencia, persona y sensores), llegar y salir de casa, comprobación al abrir, actividad física y Bluetooth. | En tablet queda la comprobación al abrir. Movimiento y BLE dependen del soporte del teléfono. Se omite el grupo en TV. |
| Casa y conexión | Nombre de la casa si hay sesión, Conexión (dirección interna, remota, wifi, cambiar servidor o iniciar sesión, buscar servidor), Casas (cambiar, añadir o quitar). | Si falta la URL o es local, las opciones de configuración siguen directamente en el grupo. La búsqueda se omite con el entorno local activo. En TV se ofrece Casa Server si se puede abrir. Panel web si el servidor local está preparado. |
| Ayuda y privacidad | Guía del panel configurado, diagnóstico local y exportación, consentimiento de informes, versión, privacidad y licencias. | Con o sin sesión. Sin destino de informes configurado se explica la indisponibilidad. |

## Opciones que se mantienen separadas

- Los eventos de zona alimentan automatizaciones. La comprobación al abrir decide si hace falta confirmación reforzada. Los datos del móvil controlan qué se comparte. Reunirlos en un interruptor cambiaría las autorizaciones.
- Cambiar de casa selecciona una instalación guardada. Cambiar servidor o iniciar sesión modifica la conexión actual. La búsqueda y el acceso manual se han agrupado bajo Conexión cuando ya hay una dirección remota.
- Exportar un diagnóstico local y autorizar informes automáticos son decisiones independientes. La política se mantiene accesible tanto al decidir como en Acerca de.
- El consentimiento de Hogar se conserva separado del de Casa Server. En el servidor, CoreLab proporciona a Home Assistant una carpeta de solo lectura en /casa-reports. El propietario conserva acceso a la carpeta (0700) y al archivo (0600). La retirada elimina estado y temporal. No se modifican permisos del manifiesto ni se amplían los de otras aplicaciones.

## Evaluación

| Criterio | Resultado | Evidencia |
| --- | --- | --- |
| Raíz y seis grupos | Pasa | Teléfono virtual API 37, 1080 × 2400, inglés, sin cuenta. Entrada temporal de depuración ausente de la entrega. Capturas locales de los seis grupos. |
| Condiciones por dispositivo, sesión y administrador | Revisión estática | Recorrido de las ramas de HomeActivity, SettingsGroup, TvExtras, RingSettingsActivity, AlarmSettings y UpdatesPanel. |
| Privacidad | Pasa en pruebas locales | ReportMirrorTest verifica migración, modos, escritura y retirada. El lector Python de Core leyó un ejemplo ficticio y dejó de leerlo tras revocar. Sin envío a Sentry. |
| Pruebas y análisis | Pasa | 187 pruebas, incluido QR normal e invertido y YAML. Ambas compilaciones sin errores ni advertencias de Lint. Queda una sugerencia sobre estadísticas de accesos directos. |
| Servidor | Pasa en pruebas locales | 50 comprobaciones Java y tres programas de prueba Python. Reutilización de recursos y bibliotecas de 0.2.32. |
| Pendiente | Hardware y servicios | Honor, tablet, TV con mando, texto ampliado y temas, sesión remota real, reinicio de Core y Matter y montaje real en Streamer. No se ejecutaron órdenes sobre la vivienda. |
