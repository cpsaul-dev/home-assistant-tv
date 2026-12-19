# Política de privacidad de Hogar y Casa Server

[English](privacy.md) · Revisión del 19 de diciembre de 2026 · Hogar 0.3.102 y Casa Server 0.2.22 para Android

## Lo esencial

**Responsable del tratamiento de los datos que recibe el proyecto** — Saúl Castellano · [hello@cpsaul.com](mailto:hello@cpsaul.com). Puedes escribir a esta dirección para pedir ayuda, ejercer tus derechos o preguntar por la privacidad.

- **Tu instalación.** Hogar muestra y controla los dispositivos de la instancia de Home Assistant que eliges. Casa Server permite alojarla en tu propio Android. El proyecto no recibe una copia automática de tus credenciales, ubicaciones, cámaras, mapas, llamadas ni historial doméstico.
- **Lo que recibimos.** Si nos escribes, tratamos tus datos de contacto y lo que envíes para atenderte. Nuestro interés legítimo es resolver incidencias. También tratamos solicitudes de derechos para cumplir las obligaciones legales. El proveedor de correo interviene en la entrega y el almacenamiento.
- **Diagnóstico.** El registro local de Hogar está activo inicialmente. Estas versiones no envían informes automáticos al proyecto ni a Sentry. No vendemos datos personales ni incorporamos publicidad o analítica de uso en estas aplicaciones.
- **Otros destinatarios.** Según lo que actives, pueden intervenir el administrador de la vivienda, Google, proveedores de dispositivos, servicios de acceso remoto y destinos de exportación. Algunos pueden tratar datos fuera del Espacio Económico Europeo (EEE).
- **Tus opciones.** Puedes limitar permisos, desactivar funciones y solicitar acceso, rectificación o supresión, entre otros derechos. Las secciones 6 y 7 explican cómo hacerlo y dónde reclamar.

## 1. Quién decide sobre los datos

Hogar es un cliente independiente. El administrador de Home Assistant elige las cuentas, permisos, integraciones, automatizaciones, historial y copias de seguridad. Si usas la vivienda de otra persona u organización, pregunta a su administrador quién puede ver tus datos, con qué base jurídica los utiliza y cuánto tiempo los conserva. El proyecto no tiene acceso administrativo por el hecho de distribuir el software.

Los datos proceden de lo que introduces, de Android y sus sensores, de los dispositivos conectados, de Home Assistant y de las integraciones configuradas. Pueden referirse a convivientes, menores, visitantes o personas que llaman al interfono. Los horarios de luces, cerraduras y sensores pueden revelar hábitos y ausencias. Si administras la instalación, informa a las personas afectadas, limita los accesos y comprueba que tienes una base válida antes de tratar o compartir sus datos. El permiso de Android no sustituye esa base.

## 2. Qué utiliza cada función y adónde van los datos

| Función | Datos, finalidad y destino |
| --- | --- |
| Conexión y control | Dirección y puerto, sesión, identificadores de usuario, dispositivos y entidades, nombres, habitaciones, estados, consumo, historial, planos, imágenes y órdenes. Hogar usa la conexión y la sesión para consultar y controlar tu servidor. Guarda ajustes y caché en el dispositivo. Sin una conexión autorizada no puedes controlar esa vivienda. |
| Automatizaciones y NFC | Nombres, reglas, condiciones, acciones, identificadores y datos de etiquetas. Hogar lee o escribe etiquetas y comunica eventos y confirmaciones a Home Assistant para ejecutar las reglas. Las etiquetas físicas pueden conservar datos legibles por otros lectores. |
| Zona y proximidad opcionales | **Hogar puede usar la ubicación precisa en segundo plano, incluso cuando la aplicación está cerrada o no está en uso**, para detectar entradas y salidas de Casa. Guarda las coordenadas y el radio de la zona en el móvil, compara la posición con esa zona y puede utilizar actividad física, pasos, identificadores y potencia de señal Bluetooth para buscar la cerradura. Envía eventos de zona o confirmaciones al servidor configurado. |
| Cerraduras, interfono y widget | Android verifica la biometría. Hogar recibe el resultado, sin la imagen ni la plantilla de tu huella. Puede comunicar una confirmación o una orden de apertura al servidor. Los widgets y avisos pueden exponer información a quien vea la pantalla bloqueada. |
| Vinculación | La cámara lee códigos QR. Para un accesorio Matter nuevo, el asistente de Google Play gestiona el alta en Thread o Wi-Fi. Hogar transmite a Home Assistant por conexión cifrada la dirección local y el código de configuración. También puede usar el código compartido por otra plataforma. |
| Interfono y cámaras | Las integraciones configuradas pueden transmitir imagen, audio, timbrazos y datos de conexión. Al hablar, el audio del micrófono se transmite por el servicio de llamada. Puedes guardar voluntariamente una muestra de diagnóstico WAV por separado. No se adjunta al informe técnico. |
| Casa Server | Aloja configuración, cuentas, credenciales de integraciones, base de datos, registros y copias que crees. Puede gestionar Matter, anuncios Bluetooth, túneles y avisos. La vinculación local comunica el puerto a Hogar. El acceso posterior a los datos depende de la sesión. |

## 3. Permisos de Android

Estos son los permisos declarados en las APK revisadas. Android concede algunos automáticamente y puede pedir otros al activar una función. Los nombres de los ajustes varían según el dispositivo. Si deniegas un permiso opcional, se limita la función asociada. Por ejemplo, consultar luces no requiere ubicación ni micrófono.

| Aplicación | Permiso o acceso | Para qué sirve |
| --- | --- | --- |
| Ambas | Internet y estado de red | Comunicarse con el servidor y los servicios configurados, detectar cambios de conectividad. |
| Ambas | Buscar y conectar dispositivos Bluetooth | Detectar accesorios. Hogar puede evaluar la proximidad. Casa Server puede actuar como puente Bluetooth. |
| Ambas | Inicio al arrancar, servicios en primer plano y uso especial | Recuperar funciones habilitadas al reiniciar, mantener servicios del servidor o escuchar avisos y llamadas. Android puede mostrar un indicador persistente. |
| Hogar | Ubicación aproximada, precisa y en segundo plano, reconocimiento de actividad, servicio de dispositivo conectado | Detectar la zona y el movimiento y realizar búsquedas de proximidad con la pantalla bloqueada. |
| Hogar | Cámara y NFC | Escanear códigos y leer o programar etiquetas. |
| Hogar | Micrófono y modificación del audio | Hablar por el interfono, gestionar la salida de sonido y obtener muestras si lo solicitas. |
| Hogar | Biometría y huella | Solicitar al sistema la autenticación para acciones protegidas. |
| Hogar | Notificaciones, vibración, pantalla completa, recepción de mensajes de Google y activación temporal del dispositivo | Entregar avisos, procesar mensajes y mostrar llamadas entrantes según los ajustes del sistema. |
| Hogar | Solicitar instalación de paquetes | Abrir el instalador de Casa Server si lo eliges. Android controla la autorización. |
| Casa Server | Multidifusión Wi-Fi | Descubrir servicios de la red local. |

Los permisos internos de vinculación local y de recepción de eventos restringen qué aplicaciones pueden invocar esos componentes. Los archivos que importas o exportas se eligen con el selector de Android.

## 4. Avisos y terceros

Puedes elegir un canal por móvil. La conexión de Hogar a tu servidor desde otro dispositivo usa HTTPS o WebSocket seguro. En el mismo Android puede usarse el bucle local. Tu servidor puede leer el contenido. Todos los móviles vinculados a la cuenta destinataria podrían recibir el aviso. En los tres canales, pulsar una acción comunica su identificador a Home Assistant con tu sesión. Las trazas de automatización pueden conservar el mensaje y la respuesta.

- **Home Assistant directo.** La integración mobile_app registra un identificador aleatorio, un nombre derivado y las versiones de la aplicación y Android. Las notificaciones y confirmaciones usan la conexión segura con tu servidor. El identificador del canal se guarda cifrado en el móvil. El registro permanece hasta que lo retires de Aplicación móvil.
- **ntfy.** El servicio de Casa Server procesa título, texto, prioridad, botones e identificador del usuario localmente, sin enviar los mensajes a ntfy.sh ni conservar una cola de entrega.
- **Firebase Cloud Messaging (FCM).** El administrador elige su propio proyecto. Google procesa identificadores de instalación, token, datos de conexión, prioridad y una referencia temporal. Hogar obtiene el texto desde Home Assistant. La referencia es válida durante 90 segundos. El servidor descarta las entradas caducadas de memoria en solicitudes posteriores o al reiniciar. Casa Server guarda cifradas las credenciales de envío y la relación de tokens, usuarios e identificadores aleatorios. Consulta la [privacidad de Firebase](https://firebase.google.com/support/privacy).
- **Ring.** Para avisar de llamadas, el servidor puede vincular el identificador aleatorio del móvil, la cuenta y la entidad del timbre. Comunica la entidad y la hora del evento. Las pruebas usan una referencia aleatoria. El aviso no contiene audio ni autoriza la apertura. La escucha directa puede mantenerse en segundo plano. El servicio de llamada tiene su propio tratamiento. Consulta la [política de Ring](https://ring.com/privacy-notice).

Al consultar documentación o descargar un instalador, [GitHub](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement) y su red de distribución reciben datos como la IP y el recurso solicitado. Si configuras un túnel o proxy, por ejemplo [Cloudflare](https://www.cloudflare.com/privacypolicy/), el operador puede tratar metadatos y, si termina la conexión TLS, acceder al contenido. HTTPS no garantiza cifrado de extremo a extremo frente a ese intermediario. Las integraciones, [servicios de Google](https://policies.google.com/privacy) y destinos de exportación que elijas pueden aplicar condiciones propias.

## 5. Qué recibe el proyecto y con qué base jurídica

**Soporte voluntario.** Si nos escribes, recibimos tu dirección, nombre si figura, fecha, contenido y adjuntos que decidas enviar. Los usamos para responder, reproducir fallos y corregirlos por nuestro interés legítimo en mantener el software y prestar ayuda (art. 6.1.f RGPD). No necesitas enviar un informe para utilizar Hogar. Sin información suficiente quizá no podamos investigar una incidencia. Solo deben acceder el responsable y los proveedores de correo y alojamiento necesarios para gestionar la consulta. Conservamos la información mientras sea necesaria para resolverla y hacer seguimiento, salvo que haya una obligación legal o sea necesario defender una reclamación concreta.

**Solicitudes de derechos.** Tratamos tu contacto, petición, respuesta y, si hay dudas razonables, los datos mínimos adicionales para verificar tu identidad. La base es el cumplimiento de obligaciones legales (art. 6.1.c y arts. 12 a 22 RGPD). Conservamos la constancia necesaria para demostrar la atención de la solicitud durante los plazos legales aplicables. Podremos comunicar datos a una autoridad competente si nos obliga la ley.

**Diagnóstico local y exportación.** El registro de Hogar se reinicia al alcanzar aproximadamente 48 KiB. Puede incluir fechas, horas, códigos de cierre, conexión y emparejamiento, códigos de Google Play y número de servidores detectados. Puede revelar cuándo utilizaste la aplicación. El informe añade identificador y versión de la app, compilación, nivel de Android y arquitecturas compatibles. Exportar guarda una copia donde elijas. Compartir la entrega a la aplicación seleccionada. Si eliges la nube, su proveedor recibe el archivo. Revisa y elimina datos privados antes de enviarlo. Evita contraseñas, tokens, códigos QR, direcciones, mapas y grabaciones de otras personas. Una incidencia pública de GitHub es visible para otras personas.

**Sentry.** Las APK indicadas no tienen destino de envío configurado. El código opcional prevé enviar, previa activación en Diagnóstico, un identificador aleatorio por evento, código de error, versión, plataforma, nivel de Android y gravedad. El receptor también podría ver la IP de conexión. El envío no adjunta el registro local. Antes de activar este tratamiento en otra versión habrá que informar del proveedor, región, conservación y garantías, solicitar consentimiento (art. 6.1.a RGPD) y permitir retirarlo en el mismo ajuste.

**Transferencias internacionales.** La ubicación del tratamiento de los servicios elegidos por el administrador depende del proveedor y del contrato de esa instalación. Consulta al administrador sobre destinos y garantías. Para los tratamientos bajo nuestra responsabilidad, si hay transferencias fuera del EEE sujetas al RGPD, debemos identificar el destino y el mecanismo aplicable, como una decisión de adecuación o cláusulas contractuales tipo con las medidas adicionales necesarias. Puedes solicitar información y copia de las garantías en el correo de contacto.

## 6. Cómo controlar y borrar los datos

1. **Permisos y avisos.** En Android → Aplicaciones → Hogar o Casa Server, revisa Permisos y Notificaciones. Puedes ocultar contenido en la pantalla bloqueada. Desactiva las automatizaciones que ya no uses en Home Assistant.
2. **Desvinculación.** Antes de desinstalar, con el servidor accesible, elige Ajustes → Avisos y permisos → Avisos de Home Assistant → Desactivar avisos. Cierra la suscripción o intenta retirar el token FCM. Ring se gestiona por separado. Tras un fallo de conexión o cambio de cuenta pueden quedar registros de móviles o timbres en el servidor. Pide al administrador que los revise. En Casa Server, Notificaciones → Eliminar Firebase y sus registros afecta a todos los móviles vinculados.
3. **Diagnóstico.** En Ajustes → Ayuda y diagnóstico → Diagnóstico puedes desactivar y borrar el registro local. Los informes manuales conservarán datos de la app y del sistema, sin eventos ni historial de cierres. El cambio no borra los registros de Android ni copias anteriores.
4. **Sesión y archivos.** Hogar cifra la credencial local con AES-GCM y una clave de Android Keystore. Otros ajustes y la caché se guardan en el espacio privado de la app. Pueden permanecer hasta borrar sus datos o desinstalarla. Revoca también la sesión o token en el perfil de Home Assistant. Elimina aparte los archivos exportados, muestras WAV, copias de claves y datos de etiquetas cuando corresponda.
5. **Servidor.** Borrar Hogar no elimina Casa Server, cuentas, historial, trazas, registros ni copias de seguridad. Su administrador controla la conservación según las integraciones, ajustes de purga y rotación de copias. Solicita el borrado en cada destino, incluidos los proveedores externos que hayas utilizado.

## 7. Tus derechos

Escribe a [hello@cpsaul.com](mailto:hello@cpsaul.com) indicando qué solicitas y, si corresponde, la fecha o referencia de tu consulta. Puedes pedir acceso y copia, rectificación, supresión, limitación y, cuando proceda, portabilidad. Puedes oponerte por motivos de tu situación particular al tratamiento basado en interés legítimo. Si el tratamiento se basa en consentimiento, puedes retirarlo en cualquier momento sin afectar a la licitud del tratamiento anterior. El proyecto no realiza perfiles ni toma decisiones exclusivamente automatizadas que produzcan efectos jurídicos o similares significativos sobre ti.

Responderemos sin dilación indebida y, en general, en un mes. Si la complejidad o el número de solicitudes exige hasta dos meses adicionales, te informaremos durante el primer mes y explicaremos el motivo. El ejercicio de derechos es en principio gratuito. Puedes reclamar ante la [autoridad de protección de datos](https://www.edpb.europa.eu/about-edpb/about-edpb/members_en) de tu residencia habitual, lugar de trabajo o lugar de la presunta infracción, y acudir a los tribunales.

Publicaremos aquí las revisiones con su fecha e informaremos de los cambios sustanciales antes de aplicar nuevas finalidades. Consulta el [RGPD](https://eur-lex.europa.eu/eli/reg/2016/679/oj/spa), en especial los artículos 12 a 22 y 44 a 49.
