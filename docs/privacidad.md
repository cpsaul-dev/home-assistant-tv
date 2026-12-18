# Política de privacidad de Hogar / Home

Vigente desde el 18 de diciembre de 2026 para el cliente Android 0.3.93.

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
| Diagnóstico | El registro local de eventos se reinicia al alcanzar aproximadamente 48 KiB. Al exportarlo se incluyen datos técnicos. Revisa cualquier archivo antes de compartirlo. Esta versión no incorpora Sentry, Firebase ni ntfy. |

## Destinatarios, conexión y conservación

Hogar utiliza HTTPS para acceder a tu servidor desde otro dispositivo. El servidor del mismo Android también puede usar la dirección de bucle local. Si has configurado un proxy o un túnel, su operador puede procesar el tráfico según tu configuración. HTTPS por sí solo no garantiza cifrado de extremo a extremo frente a ese intermediario.

Home Assistant y los proveedores que hayas habilitado, como Ring, pueden recibir datos para prestar sus servicios. Al consultar la guía o descargar Casa Server, GitHub y su red de distribución reciben datos de conexión como tu dirección IP. Esos proveedores aplican sus políticas y pueden tratar datos fuera del Espacio Económico Europeo. Consulta las condiciones de cada servicio antes de habilitarlo. El proyecto no vende información personal ni incorpora publicidad en el cliente.

La configuración, credencial y caché locales pueden permanecer hasta que borres los datos de Hogar o lo desinstales. Las copias exportadas y los datos del servidor tienen una conservación independiente. Para eliminar el acceso, revoca la sesión o el token en el perfil de Home Assistant, desactiva las automatizaciones que ya no uses y elimina los archivos exportados. Borrar Hogar no elimina Casa Server, sus cuentas, las copias de seguridad ni el historial de Home Assistant.

## Tus opciones

Puedes revocar permisos desde Ajustes de Android → Aplicaciones → Hogar → Permisos. Eso puede impedir el funcionamiento de los avisos o controles asociados. Para borrar registros del servidor, dirígete a su administrador.

Si escribes al contacto del proyecto, se usarán tu correo y los datos que aportes para responder y gestionar la incidencia, con base en el interés legítimo de prestar asistencia. Se eliminarán cuando deje de ser necesario conservarlos para ese fin, salvo obligaciones legales. Evita enviar contraseñas, direcciones privadas, mapas o grabaciones de terceros.

Puedes solicitar acceso, rectificación, supresión, limitación, oposición o portabilidad cuando proceda y retirar cualquier consentimiento otorgado. Puedes reclamar ante la autoridad de protección de datos competente en tu lugar de residencia. Cualquier cambio en el tratamiento se reflejará en esta página.
