# Política de privacidad de Hogar y Casa Server

[English](privacy.md) · Revisión del 19 de diciembre de 2026

**Responsable del tratamiento de los datos que recibe el proyecto** — Saúl Castellano · [hello@cpsaul.com](mailto:hello@cpsaul.com). Puedes escribir a esta dirección para pedir ayuda, ejercer tus derechos o preguntar por la privacidad.

Esta política explica qué datos trato como responsable de Hogar y Casa Server. **Recibo informes técnicos a través de Sentry si autorizas el envío, los mensajes que me envías y las solicitudes de privacidad.** No tengo acceso a tu instalación de Home Assistant por distribuir estas aplicaciones. Esta política no cubre los tratamientos que decides realizar en tu propia instalación.

## 1. Diagnóstico de errores con Sentry

Utilizo **Sentry** para detectar fallos, identificar las versiones afectadas, priorizar correcciones y comprobar si un problema vuelve a aparecer tras una actualización. Por ejemplo, puedo saber que ha fallado un emparejamiento, sin recibir el código del dispositivo.

**Qué recibo.** Cada informe contiene un identificador aleatorio del evento, un código de error predefinido o, si la aplicación o Home Assistant fallan, el tipo de excepción y la pila de llamadas (clase o módulo, función, archivo y línea del código), la versión de la aplicación (y de Home Assistant en Casa Server), la plataforma, el nivel de API de Android y la gravedad del fallo. También incluye el modelo y fabricante del dispositivo, la versión de Android, el tipo de dispositivo (móvil, tableta o televisor), la memoria y el almacenamiento total y libre redondeados, el tipo de red (wifi, cable o datos móviles, sin direcciones), el estado de cada parte de Casa Server (por ejemplo, «Matter activo»), los últimos 50 pasos de la aplicación como códigos fijos (pantallas abiertas y eventos técnicos, sin nombres de dispositivos ni textos), los tiempos de cada fase del arranque y, en Home Assistant, el dominio de la integración afectada (por ejemplo, «mqtt»). Cada inicio de la aplicación cuenta como una sesión que se envía al siguiente inicio indicando solo si terminó bien o con un cierre inesperado, para medir la estabilidad de cada versión. **Registros en fallos de Casa Server.** Cuando Casa Server, Home Assistant o Matter fallan, no arrancan o se quedan bloqueados, el informe incluye también las últimas líneas (como máximo 300 por archivo) del registro de pasos de Casa Server, de sus registros de ejecución y de Matter, y del registro actual y anterior de Home Assistant. Antes de enviarlas se quitan direcciones IP y MAC, URLs, correos, claves, tokens, identificadores largos e identificadores de entidades. Pueden quedar nombres que hayas puesto a dispositivos o habitaciones. Se envían como mucho con un fallo cada 30 minutos y cinco al día. El botón **Diagnóstico → Enviar a Sentry** envía lo mismo en el momento. Si Home Assistant deja de responder durante 30 segundos, se envía en qué función estaba parado cada hilo, sin variables. Si no hay conexión, se guardan en el dispositivo hasta 10 informes y se envían más tarde; como máximo se envían 20 al día. Sentry registra la hora de recepción y recibe la dirección IP al establecer la conexión. El identificador se genera para cada informe y no identifica de forma permanente al móvil.

**Qué queda fuera.** Salvo los registros filtrados de Casa Server descritos arriba, el informe automático no incluye el texto de los errores, variables, credenciales, direcciones del servidor, nombres o estados de dispositivos, automatizaciones, ubicación, datos biométricos, imágenes ni audio. No utilizo estos informes para publicidad, seguimiento de hábitos o elaboración de perfiles.

**Tu elección.** La base jurídica es tu consentimiento (art. 6.1.a del RGPD). Si la versión incluye un destino Sentry, cada aplicación te pregunta en su primer inicio normal. Solo **Compartir** activa el envío. **Ahora no** o cerrar la pregunta deja el envío desactivado. Puedes continuar sin compartir y no te lo volveré a preguntar en cada inicio. Una versión sin destino configurado no envía informes.

En Hogar abre **Ajustes → Privacidad** o, antes de conectar tu vivienda, **Acerca de → Privacidad**. En Casa Server selecciona **Privacidad** en el panel principal. Puedes elegir **Compartir** o **Dejar de enviar errores**. Retirar el consentimiento detiene los nuevos envíos sin afectar a los anteriores. El registro local y las exportaciones manuales se controlan por separado.

Cada aplicación recuerda en el dispositivo la decisión, su fecha y la versión del aviso asociada al destino. No se incluye esta preferencia en los informes. La elección se conserva al actualizar la aplicación y se sustituye si la cambias. Borrar los datos de la app o desinstalarla elimina la preferencia. Un nuevo destino o una nueva versión de la solicitud requiere otra decisión.

**Destinatarios y conservación.** Functional Software, Inc. (Sentry) procesa los eventos por mi cuenta con ayuda de sus [subencargados](https://sentry.io/legal/subprocessors/). El periodo previsto para estos informes es de 30 días. Antes de habilitar el servicio se debe verificar la retención del proyecto, el alojamiento en la UE y la exclusión de la IP de los eventos almacenados. Si necesitas información sobre un informe anterior, indica la aplicación, la versión y la hora aproximada del fallo. Estos datos pueden no bastar para distinguir tu evento.

## 2. Consultas e informes que me envías

Si me escribes, recibo tu dirección de correo, el nombre que figure en el mensaje, la fecha, el contenido y los archivos que decidas adjuntar. Un informe exportado manualmente puede incluir horarios de uso, datos del sistema, cierres y eventos de conexión o vinculación. **Exportarlo no me lo envía.** Revisa el archivo antes de compartirlo y elimina secretos y datos de otras personas.

Uso esa información para responderte, reproducir el problema y corregirlo. Mi base jurídica es el interés legítimo en prestar asistencia y mantener el software (art. 6.1.f del RGPD). El envío es voluntario. Sin detalles suficientes quizá no pueda investigar la incidencia. Mi proveedor de correo procesa los mensajes para entregarlos y almacenarlos. Los conservo mientras sean necesarios para resolver la consulta y hacer seguimiento, salvo obligación legal o necesidad de defender una reclamación concreta.

## 3. Solicitudes de privacidad

Trato tus datos de contacto, petición y respuesta para cumplir mis obligaciones legales (arts. 6.1.c y 12 a 22 del RGPD). Si hay dudas razonables sobre tu identidad, puedo pedirte los datos adicionales mínimos para verificarla. Conservo la constancia necesaria para acreditar la atención de la solicitud durante los plazos legales aplicables. Puedo comunicar información a una autoridad competente cuando la ley lo exija.

## 4. Transferencias internacionales

Sentry y sus proveedores pueden tratar información fuera del Espacio Económico Europeo, incluidos Estados Unidos. El [acuerdo de tratamiento de Sentry](https://sentry.io/legal/dpa/) contempla el uso de las cláusulas contractuales tipo de la Comisión Europea, según corresponda. Puedes pedirme información sobre los destinos y una copia de las garantías aplicables al tratamiento de tus datos.

## 5. Cómo ejercer tus derechos

Escribe al correo indicado al principio. Puedes solicitar acceso y copia, rectificación, supresión, limitación del tratamiento y, cuando proceda, portabilidad. Puedes oponerte al tratamiento basado en interés legítimo por motivos relacionados con tu situación particular. No tomo decisiones exclusivamente automatizadas que produzcan efectos jurídicos o similares significativos sobre ti.

Responderé sin dilación indebida y, en general, en un mes. Si la complejidad o el número de solicitudes requiere hasta dos meses adicionales, te informaré dentro del primer mes y explicaré el motivo. El ejercicio de derechos es en principio gratuito. Puedes reclamar ante la [autoridad de protección de datos](https://www.edpb.europa.eu/about-edpb/about-edpb/members_en) de tu residencia habitual, lugar de trabajo o lugar de la presunta infracción y acudir a los tribunales.
