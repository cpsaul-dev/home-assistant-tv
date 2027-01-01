# Política de privacidad de Hogar y Casa Server

Última modificación: 1 de enero de 2027. [English](privacy.md)

Esta política explica qué datos tratan Hogar y Casa Server, y qué ocurre con ellos. Hogar es la app para manejar tu casa desde el móvil, la tablet o la tele. Casa Server es la app que pone en marcha Home Assistant en un Google TV Streamer. Sigue el Reglamento (UE) 2016/679 (RGPD) y la Ley Orgánica 3/2018 (LOPDGDD).

<section class="sum" markdown="1">

## De un vistazo

- **¿Tengo que crear una cuenta?** No con el desarrollador. Entras con la cuenta de tu propio Home Assistant.
- **¿Dónde están los datos de mi casa?** En tu servidor y en tus dispositivos. El desarrollador no los recibe ni puede entrar en tu casa.
- **¿Se usa mi ubicación?** Solo si activas una función que la necesita. Si la app la envía, va a tu Home Assistant y no al desarrollador.
- **¿Hay publicidad?** No, y tus datos no se venden.
- **¿Qué recibe el desarrollador?** Lo que tú le escribas y, solo si los aceptas, informes de fallos.
- **¿Sale algo más de mi casa?** Solo con las funciones que lo necesitan, como los avisos por Firebase, el túnel de Cloudflare o las llamadas de Ring.

</section>

## 1. ¿Quién es el responsable del tratamiento?

| | |
|---|---|
| **Responsable** | Saúl Castellano Pacheco, desarrollador de Hogar y Casa Server (cpsauldev) |
| **País** | España |
| **Correo para asuntos de privacidad** | [hello@cpsaul.com](mailto:hello@cpsaul.com) |

No hay un delegado de protección de datos, porque no es obligatorio en este caso.

El desarrollador es responsable de los datos del apartado 2. Los demás se quedan en tu casa o van a un servicio que tú eliges, que los trata según su propia política.

## 2. ¿Qué datos recibe el desarrollador, para qué y durante cuánto tiempo?

### 2.1. Informes de fallos

Están desactivados hasta que los aceptas. Cada app te lo pregunta por separado. Si no aceptas, todo funciona igual. Si aceptas, la app envía informes cuando falla, cuando se bloquea o cuando no funciona una parte importante, como la conexión o el arranque del servidor. Incluyen:

- El tipo de error, en qué parte del programa ocurrió y cuándo.
- La versión de la app y, en Casa Server, la de Home Assistant.
- El fabricante, el modelo y el tipo de dispositivo, la versión de Android, y la memoria y el espacio, redondeados.
- El tipo de red (wifi, cable o datos móviles), sin direcciones.
- Los últimos 50 pasos de la app, como códigos fijos. Por ejemplo, qué pantalla se abrió.
- En Casa Server, el estado de cada parte del servidor y el tipo de integración que falló, por ejemplo «mqtt».
- Un número aleatorio, distinto en cada informe.

Además, cada app envía cuánto tarda en arrancar y si la sesión anterior terminó bien o con un cierre inesperado.

**Registros de Casa Server.** Cuando falla el servidor, el informe lleva también las últimas líneas de los registros de Casa Server, Home Assistant y Matter, 300 como máximo por archivo. Antes de enviarlas, la app quita las direcciones IP y MAC, los enlaces, los correos, las claves y los identificadores de tus dispositivos. **Pueden quedar los nombres que hayas puesto a dispositivos o habitaciones.** El botón Diagnóstico > Enviar a Sentry envía lo mismo cuando lo pulsas.

Salvo lo que pueda quedar en esos registros, los informes no incluyen el mensaje del error, tus contraseñas, la dirección de tu servidor, los nombres o estados de tus dispositivos, tus automatizaciones, tu ubicación, imágenes ni audio. Los recibe Sentry, que los guarda por encargo del desarrollador. Tu dirección IP llega a Sentry con la conexión, pero no se guarda en el informe.

- **Finalidad**: encontrar y corregir fallos.
- **Base jurídica**: tu consentimiento (artículo 6.1.a del RGPD). Puedes retirarlo cuando quieras, en Ajustes > Privacidad en Hogar y en Privacidad en Casa Server.
- **Conservación**: cada informe se borra como máximo a los 90 días.

### 2.2. Lo que tú envías

Si escribes al desarrollador, recibe tu dirección de correo y lo que le cuentes. Las dos apps pueden guardar un archivo de diagnóstico en el dispositivo. Guardarlo no lo envía: revísalo antes de compartirlo, porque puede contener horarios de uso y datos del sistema. En GitHub, lo que publiques en una incidencia lo puede ver cualquiera.

- **Finalidad**: responderte y resolver el problema.
- **Base jurídica**: el interés legítimo en atender a quien escribe (artículo 6.1.f del RGPD) y, si ejerces un derecho, la obligación legal de atenderlo (artículo 6.1.c).
- **Conservación**: hasta resolver tu consulta y, como máximo, un año después, salvo que una ley obligue a conservarlo más tiempo.

### 2.3. Google Play

Si instalas Hogar desde Google Play, cuando esté disponible allí, Google trata los datos de la descarga según su [política de privacidad](https://policies.google.com/privacy?hl=es). Muestra al desarrollador estadísticas agrupadas de instalaciones, las reseñas que publiques y, si compartes los datos de uso y diagnóstico de tu Android con Google, información sobre fallos. El desarrollador las usa para mejorar la app, por su interés legítimo (artículo 6.1.f del RGPD).

### 2.4. La página web

La web no tiene cookies, formularios ni estadísticas. Está alojada en GitHub Pages, y GitHub registra la dirección IP de quien la visita por seguridad, según su [declaración de privacidad](https://docs.github.com/es/site-policy/privacy-policies/github-general-privacy-statement). El desarrollador no recibe esas direcciones. La base jurídica es el interés legítimo en ofrecer la página de forma segura (artículo 6.1.f del RGPD).

## 3. ¿Qué envía Hogar a tu Home Assistant?

Hogar se conecta al servidor que tú eliges. Le envía tus órdenes y lee el estado de tus dispositivos. Si en tu casa hay varias personas, quien administra Home Assistant puede ver lo que envía cada móvil.

Cada una de estas funciones está desactivada hasta que la activas:

- **Estoy en casa.** Hogar envía la posición de tu móvil cuando entras o sales de la zona de casa, al activar la función y después de reiniciar el móvil. Si falla el envío, lo repite más tarde. No envía tu recorrido. Funciona con la app cerrada, y por eso Android te pide permitir la ubicación todo el tiempo.
- **Cerca de la puerta y avisos al entrar o salir.** El móvil comprueba si estás en la zona de casa y si la cerradura está cerca por Bluetooth. Envía a tu Home Assistant el resultado, por ejemplo que acabas de llegar, pero no tus coordenadas. También pueden funcionar con la app cerrada.
- **Datos del móvil.** Eliges uno a uno: la batería, el nombre de la wifi, la próxima alarma, el modo No molestar y los pasos del día.
- **Avisos.** El móvil se registra en tu Home Assistant con un identificador aleatorio, la versión de la app y la de Android.

La posición la calculan Android y los servicios de Google Play, según los ajustes de ubicación de tu móvil. Para dejar de enviar algo, desactívalo en Hogar o retira el permiso en Android. Lo que ya recibió tu Home Assistant se borra allí.

## 4. ¿Qué datos van a otros servicios?

En todas estas funciones, el servicio recibe además tu dirección IP.

### 4.1. Avisos con Firebase

Es opcional, y hay otras dos formas de recibir avisos que no usan Firebase. Funciona con un proyecto de Firebase de quien administra el servidor, no del desarrollador. Google recibe el identificador de avisos de tu móvil, un identificador de la instalación, y datos técnicos del dispositivo y de la app. **El texto del aviso no pasa por Google**: el mensaje solo lleva una referencia aleatoria, y Hogar pide el texto a tu Home Assistant. Lo explica la [documentación de Firebase](https://firebase.google.com/support/privacy).

### 4.2. Acceso desde fuera con Cloudflare

Casa Server puede abrir un túnel de Cloudflare con tu propia cuenta. Está apagado hasta que pones tu token. Mientras lo usas, lo que va entre tu móvil y tu casa pasa por Cloudflare, que cifra las conexiones, pero técnicamente puede ver su contenido. Se aplica su [política de privacidad](https://www.cloudflare.com/es-es/privacypolicy/).

### 4.3. Ring

Si recibes llamadas del portero Ring en Hogar, el audio va entre tu móvil y el portero a través de Ring. El micrófono solo se usa durante la llamada. Hogar no guarda las conversaciones. Si grabas una muestra para ajustar el sonido, se queda en la memoria del móvil hasta que la guardas o sales. Se aplica la [política de privacidad de Ring](https://ring.com/privacy-notice).

### 4.4. GitHub

Las versiones de Hogar que pueden instalar Casa Server lo descargan de GitHub. En el dispositivo que tiene Casa Server, Hogar también consulta allí si hay una versión nueva. GitHub recibe qué archivo pides, pero no los datos de tu casa. Se aplica su [declaración de privacidad](https://docs.github.com/es/site-policy/privacy-policies/github-general-privacy-statement).

### 4.5. Dispositivos Matter

Para añadir un dispositivo Matter, Hogar usa el asistente de los servicios de Google Play. Google trata los datos de ese proceso según su [política de privacidad](https://policies.google.com/privacy?hl=es).

### 4.6. Home Assistant y sus integraciones

Casa Server incluye Home Assistant, un proyecto independiente. Puede conectarse a internet por su cuenta, por ejemplo para buscar actualizaciones o descargar componentes, y te pregunta si quieres compartir estadísticas con sus autores. Lo explica en su [página de privacidad](https://www.home-assistant.io/privacy/). Cada integración que añades, como Alexa, Ring o la de tu robot, puede enviar datos a su fabricante.

## 5. ¿Qué se queda en tus dispositivos?

**En Hogar**: la dirección de tu servidor, tu sesión, tus ajustes y una copia del último estado de tu casa, para abrir más rápido.

**En Casa Server**: todo tu Home Assistant, con su historial, sus usuarios y sus contraseñas, y las claves de tu red Matter. La copia de seguridad que exportas contiene esas contraseñas y claves, y **no está cifrada**. Guárdala en un lugar seguro.

Las dos apps quedan fuera de las copias de seguridad de Android.

Hogar usa estos permisos. Android te pregunta antes de conceder los más delicados:

- **Ubicación, también en segundo plano**: para las funciones del apartado 3 y para leer el nombre de la wifi.
- **Dispositivos cercanos (Bluetooth)**: para saber si la cerradura está cerca.
- **Actividad física**: para los pasos del día y para saber si llegas andando.
- **Cámara**: para leer códigos QR. Las imágenes se leen en el móvil y no se guardan.
- **Micrófono**: para hablar por el portero.
- **NFC**: para leer y grabar etiquetas.
- **Huella o cara**: para confirmar acciones como abrir la puerta. La comprobación la hace Android, y la app solo recibe si ha salido bien.
- **Notificaciones, alarmas, mostrarse sobre otras apps y pantalla completa**: para los avisos y las llamadas.
- **Instalar aplicaciones**: para instalar Casa Server. Android te pide confirmarlo.

Casa Server usa la red, el Bluetooth, si activas el puente para tus sensores, y el arranque automático. Con el puente, Home Assistant recibe las señales Bluetooth que están al alcance, también las de aparatos de otras personas.

Si Hogar lee un aviso en voz alta, entrega el texto al motor de voz que tengas en Android.

## 6. Las demás personas de tu casa

Tu sistema puede guardar cuándo entra alguien, la imagen de una cámara o la ubicación de un móvil. Tú decides qué se guarda y quién lo ve. Avisa a las personas de tu casa y a quien la visita. Si lo usas fuera del ámbito doméstico, por ejemplo en un negocio o en un piso que alquilas, puedes ser responsable de esos datos según el RGPD.

## 7. ¿A quién se comunican los datos?

Los datos que recibe el desarrollador no se venden ni se ceden, salvo obligación legal. Los informes de fallos los trata, por encargo suyo, [Sentry](https://sentry.io/privacy/) (Functional Software, Inc.). El proveedor de correo trata los mensajes que envías. Los demás datos van a los servicios del apartado 4.

## 8. ¿Hay transferencias internacionales?

Los informes de fallos se guardan en Alemania. Sentry es una empresa de Estados Unidos, y podría tratarlos desde allí o desde otros países. Se apoya en el Marco de Privacidad de Datos entre la UE y Estados Unidos y en las cláusulas contractuales tipo de la Comisión Europea, según explica en [su documento sobre transferencias](https://sentry.io/astro-assets/trust/International-Data-Transfers-With-Sentry-2025-12-26.pdf).

Google, Cloudflare, Ring, GitHub y los fabricantes de tus integraciones pueden tratar datos fuera del Espacio Económico Europeo, sobre todo en Estados Unidos. Sus políticas explican con qué garantías.

## 9. ¿Qué derechos tienes?

Puedes pedir el acceso a tus datos, su rectificación o supresión, la limitación de su tratamiento y su portabilidad, y oponerte a los tratamientos basados en el interés legítimo. También puedes retirar tu consentimiento en cualquier momento, sin que eso afecte a lo que se hizo antes.

Escribe a [hello@cpsaul.com](mailto:hello@cpsaul.com). Es gratis, y recibirás una respuesta en el plazo de un mes. Los informes de fallos no llevan tu nombre ni tu cuenta, así que puede que no sea posible saber cuál es el tuyo. Ayuda que digas la app, la versión y la hora aproximada.

Si crees que tus datos no se tratan bien, puedes reclamar ante la [Agencia Española de Protección de Datos](https://www.aepd.es) o la autoridad de tu país.

Para los datos que están en un servicio del apartado 4, dirígete a ese servicio.

## 10. ¿Cómo borras tus datos?

- **En Hogar**: al desinstalarla se borra lo que guarda en el dispositivo. Quita también el móvil en tu Home Assistant, en Ajustes > Dispositivos y servicios > Aplicación móvil.
- **En Casa Server**: al desinstalarla se borra todo tu Home Assistant. Exporta antes una copia si quieres conservarlo.
- **En Firebase y Cloudflare**: borra el proyecto o el túnel en tu cuenta de ese servicio.
- **Informes de fallos**: se borran solos en el plazo del apartado 2.1.

## 11. ¿Están seguros tus datos?

Tu sesión y los tokens se guardan cifrados con el almacén de claves de Android. Las conexiones con los servicios del apartado 4 van cifradas. Hogar solo se conecta a tu Home Assistant por `https://`, salvo cuando los dos están en el mismo dispositivo.

Ningún sistema es infalible. Bloquea tus dispositivos, usa contraseñas distintas y mantén las apps actualizadas.

## 12. ¿Es obligatorio dar datos? ¿Y si eres menor?

No es obligatorio. Sin los datos que necesita una función, solo deja de funcionar esa función.

Para aceptar los informes de fallos tienes que tener la edad que pide la ley de tu país, que en España son 14 años. Si tienes menos, tiene que aceptarlos tu padre, tu madre o quien te tutele.

El desarrollador no toma decisiones automatizadas ni elabora perfiles.

## 13. Enlaces y cambios

Las apps y esta política tienen enlaces a otros sitios, que tienen sus propias políticas. Si esta política cambia, cambiará la fecha del principio. Si cambia lo que se envía en los informes de fallos, la app te lo volverá a preguntar.
