# Política de privacidad de Hogar / Home

Vigente desde el 18 de diciembre de 2026 para el cliente Android 0.3.96 y las funciones de avisos de Casa Server 0.2.21.

**Responsable y contacto del proyecto**
Saúl Castellano · [hello@cpsaul.com](mailto:hello@cpsaul.com)

Hogar es un cliente independiente de Home Assistant. Eliges el servidor y las integraciones. Quien administra esa instalación decide qué dispositivos se conectan, qué eventos se registran y quién accede al historial. Si utilizas un servidor administrado por otra persona, consúltale antes de activar la ubicación o de compartir datos de otras personas.

## Qué usa la aplicación

| Función | Información y finalidad |
| --- | --- |
| Conexión | Dirección del servidor, credencial de sesión, identificadores, habitaciones, estados e historial necesario para mostrar y controlar el hogar. Hogar cifra la credencial local con AES-GCM y una clave de Android Keystore. Otros ajustes y la caché se guardan en el espacio privado de la aplicación. |
| Automatizaciones | Acciones, condiciones, identificadores de etiquetas NFC y eventos necesarios para activar las reglas configuradas en Home Assistant. |
| Zona y proximidad | Si las activas, Hogar usa ubicación incluso con la app cerrada o en segundo plano, actividad física, señales Bluetooth e intensidad para detectar entradas, salidas y proximidad. Comunica eventos al servidor configurado. No se necesita ese acceso para consultar luces. |
| Accesos | Android comprueba la biometría. Hogar recibe el resultado de la comprobación y puede comunicar una confirmación al servidor. Hogar no recibe la imagen ni la plantilla de tu huella. |
| Cámara y micrófono | La cámara permite leer códigos de vinculación. Los códigos pueden contener datos de configuración. El interfono puede procesar y transmitir audio a través de la integración de llamadas. Las cámaras configuradas pueden mostrar imágenes del hogar. Grabar una muestra de diagnóstico de audio y guardarla en WAV son acciones voluntarias. |
| Avisos y widgets | Los avisos y controles pueden mostrar información del hogar en la pantalla de bloqueo. Puedes limitarla en Android. Escuchar llamadas en segundo plano puede mantener una conexión activa. |
| Diagnóstico | Hogar registra eventos técnicos en el dispositivo para investigar fallos. El registro se reinicia al alcanzar aproximadamente 48 KiB. |

## Qué compartes al informar de un error

**En esta versión, el equipo de Hogar no recibe automáticamente informes de errores ni estadísticas de uso.** El registro local está activo por defecto. En **Ajustes → Ayuda y diagnóstico → Diagnóstico → Desactivar y borrar el registro local** puedes detenerlo y eliminar los eventos guardados por Hogar. Mientras esté desactivado, los informes manuales solo incluirán los datos de la app y del sistema, sin eventos ni historial de cierres. Esto no borra los registros propios de Android ni las copias ya exportadas. Esta compilación no tiene configurado un destino de Sentry. El registro local no autoriza el envío de informes a terceros. El funcionamiento de tus integraciones con Home Assistant es independiente del envío de informes.

El informe de diagnóstico incluye el identificador de la aplicación, la versión y compilación de Hogar, el nivel de Android y las arquitecturas compatibles. Puede incluir fechas, horas, motivos y códigos de cierre, además de eventos como la apertura de la app, errores de conexión o el número de servidores detectados. Estos datos pueden revelar cuándo utilizaste Hogar.

El diagnóstico local diferencia los intentos de emparejamiento, las respuestas del servidor y los fallos de red. Puede incluir códigos numéricos de los servicios de Google Play. Los nuevos eventos no guardan el PIN, la dirección del accesorio, el contenido del QR ni las credenciales.

Para dar de alta un dispositivo Matter nuevo en Android, Hogar inicia el asistente de los servicios de Google Play. Este gestiona la conexión del accesorio a Thread o Wi-Fi. Para completar el alta, Hogar transmite a tu Home Assistant la dirección local y el código de configuración que proporciona el asistente sobre una conexión cifrada. Si el dispositivo ya está en otra plataforma, puedes usar su código de uso compartido.

**Exportar** guarda una copia donde elijas. Si seleccionas almacenamiento en la nube, su proveedor recibe el archivo. **Compartir** entrega el informe a la aplicación que elijas en Android. Si lo envías al equipo por correo, recibiremos el informe y tu dirección de correo. Puedes cancelar antes de elegir el destino. Revisa la copia antes de enviarla. Una muestra de audio del interfono se guarda por separado y no se adjunta al informe técnico.

## Avisos opcionales de Home Assistant

Tú eliges si activas avisos y qué proveedor utilizas. La detección consulta la disponibilidad del servicio en tu Home Assistant mediante tu sesión. Las automatizaciones de tu instalación deciden el contenido y la cuenta destinataria. Todos los móviles vinculados a esa cuenta pueden recibirlos. Android puede mostrarlos en la pantalla de bloqueo. Evita incluir secretos en los mensajes.

- **Home Assistant directo** registra Hogar mediante `mobile_app` con un identificador aleatorio, un nombre derivado de él y versiones de la aplicación y Android. El móvil guarda el identificador del canal cifrado con una clave de Android Keystore. Los avisos y sus confirmaciones viajan por WebSocket sobre TLS. Al pulsar una respuesta se transmite su identificador a Home Assistant por HTTPS. La conexión utiliza cifrado de transporte. Home Assistant puede leer el contenido. El registro del dispositivo permanece en la integración Aplicación móvil hasta que lo retires.
- **ntfy** procesa el título, el texto, la prioridad, los botones y el identificador del usuario en el servidor de tu instalación. Hogar lo recibe mediante la conexión HTTPS con Home Assistant. El servicio local no utiliza ntfy.sh ni conserva una cola de mensajes. Home Assistant puede conservar el contenido en sus trazas.
- **Firebase Cloud Messaging** utiliza el proyecto configurado por quien administra tu servidor. Google procesa identificadores de instalación, el token de entrega, información de conexión, la prioridad de transporte y una referencia temporal. El texto se obtiene por separado desde Home Assistant, que conserva en memoria la referencia y el texto hasta 90 segundos de validez. Los registros caducados se descartan al procesar nuevas solicitudes o al reiniciar. Casa Server guarda cifradas las credenciales de envío y la relación de tokens, usuarios e identificadores aleatorios de móvil. Consulta la [información de privacidad de Firebase](https://firebase.google.com/support/privacy).
- En los tres proveedores, pulsar un botón envía el identificador de la acción elegida a Home Assistant mediante HTTPS con la sesión de la vivienda.
- **Desactivar avisos** en Ajustes → Avisos y permisos → Avisos de Home Assistant cierra la suscripción o intenta retirar el token FCM. Si el servidor no estaba accesible, si desinstalas directamente o cambias de cuenta, puede quedar un registro en el servidor. Su administrador puede retirar todos los registros desde Notificaciones → Eliminar Firebase y sus registros. La desactivación de estos avisos no desactiva los de otras funciones como Ring.

### Avisos de llamadas Ring

Si también activas las llamadas del interfono, Hogar vincula el identificador aleatorio del móvil, la cuenta de Home Assistant y la entidad del timbre en Casa Server. El servidor guarda esta relación para detectar timbrazos y comunicar la entidad y la hora del evento. Las pruebas de vinculación utilizan una referencia aleatoria. El canal de avisos no transporta audio ni autorizaciones de apertura. Si la desvinculación no puede llegar al servidor, puede quedar una referencia en su almacenamiento. El administrador puede gestionarla en la instalación de Home Assistant.

## Destinatarios, conexión y conservación

Hogar utiliza HTTPS para acceder a tu servidor desde otro dispositivo. El servidor del mismo Android también puede usar la dirección de bucle local. Si has configurado un proxy o un túnel, su operador puede procesar el tráfico según tu configuración. HTTPS por sí solo no garantiza cifrado de extremo a extremo frente a ese intermediario.

Home Assistant y los proveedores que hayas habilitado, como Ring, pueden recibir datos para prestar sus servicios. Al consultar la guía o descargar Casa Server, GitHub y su red de distribución reciben datos de conexión como tu dirección IP. Esos proveedores aplican sus políticas y pueden tratar datos fuera del Espacio Económico Europeo. Consulta las condiciones de cada servicio antes de habilitarlo. El proyecto no vende información personal ni incorpora publicidad en el cliente.

La configuración, credencial y caché locales pueden permanecer hasta que borres los datos de Hogar o lo desinstales. Las copias exportadas y los datos del servidor tienen una conservación independiente. Para eliminar el acceso, revoca la sesión o el token en el perfil de Home Assistant, desactiva las automatizaciones que ya no uses y elimina los archivos exportados. Borrar Hogar no elimina Casa Server, sus cuentas, las copias de seguridad ni el historial de Home Assistant.

## Tus opciones

Puedes revocar permisos desde Ajustes de Android → Aplicaciones → Hogar → Permisos. Eso puede impedir el funcionamiento de los avisos o controles asociados. Para borrar registros del servidor, dirígete a su administrador.

Si escribes al contacto del proyecto, se usarán tu correo y los datos que aportes para responder y gestionar la incidencia, con base en el interés legítimo de prestar asistencia. Se eliminarán cuando deje de ser necesario conservarlos para ese fin, salvo obligaciones legales. Evita enviar contraseñas, direcciones privadas, mapas o grabaciones de terceros.

Puedes solicitar acceso, rectificación, supresión, limitación, oposición o portabilidad cuando proceda y retirar cualquier consentimiento otorgado. Puedes reclamar ante la autoridad de protección de datos competente en tu lugar de residencia. Cualquier cambio en el tratamiento se reflejará en esta página.
