<p align="center">
  <img src="assets/casa-icon.svg" width="88" height="88" alt="Casa">
</p>

<h1 align="center">Casa</h1>

<p align="center"><strong>Tu casa inteligente, con el equipo que ya tienes</strong></p>

<p align="center"><a href="index.md">English</a> · <strong>Español</strong></p>

> **Alpha.** Casa Server, Hogar y la integración con Clean Your TV están en fase de pruebas. Las funciones y la compatibilidad pueden cambiar.

**Casa Server** ejecuta Home Assistant Core en el Google TV Streamer. **Hogar** es la aplicación para controlarlo desde el móvil, la tablet o la tele.

[Descargas APK vigentes](../README.md#current-downloads) · [Instalar Obtainium](https://github.com/ImranR98/Obtainium/releases/latest)

| Hogar | Clean Your TV |
| --- | --- |
| [<img src="assets/badge_obtainium.png" alt="Añadir Hogar a Obtainium" width="155">](https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fapp%2F%257B%2522id%2522%253A%2522org.homeruntime.tv%2522%252C%2522name%2522%253A%2522Hogar%2520%252F%2520Home%2522%252C%2522author%2522%253A%2522Casa%2520Project%2522%252C%2522url%2522%253A%2522https%253A%252F%252Fgithub.com%252Fcpsaul-dev%252Fhome-assistant-tv%2522%252C%2522additionalSettings%2522%253A%2522%257B%255C%2522filterReleaseTitlesByRegEx%255C%2522%253A%255C%2522%255EHogar%2520%252F%2520Home%2520%255B0-9%255D%255C%2522%252C%255C%2522apkFilterRegEx%255C%2522%253A%255C%2522%255Ehogar%255C%255C%255C%255C.apk%2524%255C%2522%252C%255C%2522verifyLatestTag%255C%2522%253Afalse%252C%255C%2522versionExtractionRegEx%255C%2522%253A%255C%2522%255B0-9%255D%252B%2528%253F%253A%255C%255C%255C%255C.%255B0-9%255D%252B%2529%252B%2524%255C%2522%257D%2522%257D) | [<img src="assets/badge_obtainium.png" alt="Añadir Clean Your TV a Obtainium" width="155">](https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fapp%2F%257B%2522id%2522%253A%2522com.gathin.tvhome%2522%252C%2522name%2522%253A%2522Clean%2520Your%2520TV%2520for%2520Casa%2522%252C%2522author%2522%253A%2522Casa%2520Project%2522%252C%2522url%2522%253A%2522https%253A%252F%252Fgithub.com%252Fcpsaul-dev%252Fhome-assistant-tv%2522%252C%2522additionalSettings%2522%253A%2522%257B%255C%2522filterReleaseTitlesByRegEx%255C%2522%253A%255C%2522%255EClean%2520Your%2520TV%2520for%2520Casa%2520%255B0-9%255D%255C%2522%252C%255C%2522apkFilterRegEx%255C%2522%253A%255C%2522%255Eclean-your-tv%255C%255C%255C%255C.apk%2524%255C%2522%252C%255C%2522verifyLatestTag%255C%2522%253Afalse%252C%255C%2522versionExtractionRegEx%255C%2522%253A%255C%2522%255B0-9%255D%252B%2528%253F%253A%255C%255C%255C%255C.%255B0-9%255D%252B%2529%252B%2524%255C%2522%257D%2522%257D) |

## Configurar Casa Server en Google TV Streamer

El equipo probado es el **Google TV Streamer con 4 GB de RAM**. Casa Server requiere Android 14 o posterior, kernel ARM64, espacio libre y conexión a la red local. El instalador sin conexión ocupa unos 880 MiB y la primera preparación tarda más que los arranques posteriores.

1. Descarga el [instalador firmado de Casa Server](https://github.com/cpsaul-dev/home-assistant-tv/releases/download/v0.2.0-preview.2/casa-server.apk). Abre la APK en el Streamer y aprueba la instalación cuando Android te lo pida.
2. Abre **Casa Server → Servidor → Iniciar servidor**. La tarjeta muestra **Iniciando…** en amarillo y **En marcha** en verde cuando responde.
3. En **Servidor**, elige **Abrir Home Assistant**. Crea la cuenta propietaria y completa el asistente de Home Assistant.
4. Si vas a conectar otro equipo, activa **Permitir acceso desde la red local** en las opciones del servidor. Reinícialo para aplicar el cambio.
5. Puedes activar **Iniciar al encender el dispositivo** para recuperar el servicio tras reiniciar el Streamer.

| Abrir los controles del servidor | Configurar el acceso local y el arranque automático |
| --- | --- |
| ![Menú de inicio de Casa Server](screenshots/setup/server-controls.png) | ![Opciones de red y arranque de Casa Server](screenshots/setup/server-network.png) |

Las capturas muestran la compilación probada en el Streamer.

## Conectar Hogar

1. Instala **Hogar** en un móvil, tablet o tele con Android 8 o posterior.
2. Pulsa **Emparejar con Home Assistant existente**. Elige el servidor detectado o introduce su dirección y puerto.
3. Pulsa **Iniciar sesión en Home Assistant**. En la tele también puedes autorizar desde el móvil con el QR.
4. Si tu servidor usa HTTP en una red local de confianza, usa su IPv4 privada con el puerto correspondiente y habilita la opción de HTTP en Hogar.

| Emparejar con Home Assistant | Introducir la URL e iniciar sesión |
| --- | --- |
| <img src="screenshots/setup/hogar-welcome.png" alt="Bienvenida de Hogar con el botón para emparejar" width="240"> | <img src="screenshots/setup/hogar-connection.png" alt="Formulario de conexión de Hogar" width="240"> |

## Añadir dispositivos y automatizaciones

- **Matter sobre Thread.** Puedes usar el router Thread integrado del Google TV Streamer. Si el dispositivo ya está en otro ecosistema Matter, compártelo desde ese controlador.
- **Zigbee.** Necesitas un coordinador compatible. Un coordinador Ethernet puede estar en la misma red que Casa Server. Hogar detectó un anuncio simulado durante las pruebas. El emparejamiento con un coordinador físico sigue pendiente.
- **Automatizaciones.** En Hogar abre **⋯ → Automatizaciones** para crear, editar, activar o desactivar reglas.
- **NFC y ventilación.** En móvil o tablet, elige el disparador **Etiqueta NFC** en Automatizaciones. Los recordatorios para ventilar están en Ajustes.

## Actualizar o desinstalar

Guarda fuera de la aplicación una copia de la configuración de Home Assistant y de la red Matter antes de sustituir o desinstalar Casa Server. La desinstalación borra sus datos privados. [Guía de actualización y recuperación](single-apk-runtime-research.md#installing-a-casa-server-update-over-adb)


## Qué queda por probar

- Emparejamiento con un coordinador Zigbee físico e instalación completa del servidor usando solo el mando.
- Cloudflare Access y recuperación del servidor desde una copia cifrada.
- Rama de Casa Server para tablets y pruebas físicas de las etiquetas NFC.

| Guía de la interfaz en Android TV | Cortinilla de habitaciones en Android TV | Selector de iconos |
| --- | --- | --- |
| ![Guía de la interfaz en Android TV](screenshots/hogar-guide-tv.png) | ![Cortinilla de habitaciones en Android TV](screenshots/hogar-rooms-tv.png) | ![Selector de iconos](screenshots/hogar-room-icons-tv.png) |

![Habitaciones predefinidas en Android TV](screenshots/hogar-room-presets-tv.png)

Para grabar una etiqueta, elige el disparador NFC en Automatizaciones y guarda. El móvil graba la etiqueta y reemplaza el contenido NDEF anterior.

Mantén pulsada una habitación o **Todas** para abrir el editor.

![Edición de habitaciones con el mando](screenshots/hogar-room-edit-tv.png)

Añade disparadores desde el editor de automatizaciones. Puedes elegir los que publica Home Assistant, usar una etiqueta NFC o dejar la ejecución manual.

![Disparadores en Android TV](screenshots/hogar-automation-triggers-tv.png)
