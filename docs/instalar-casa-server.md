# Instalar Casa Server desde Hogar

¿Ya tienes Home Assistant? Elige **Sí, conectar con mi servidor**. Autoriza la conexión a tu servidor. Puedes introducir su dirección HTTPS si la búsqueda no lo encuentra. No necesitas instalar otro servidor.

## Primera instalación

1. Abre Hogar en el Google TV Streamer. Elige **No, necesito instalar uno**. En móvil o tablet verás cómo completar la instalación desde el Streamer. **Ver proyecto y guía en GitHub** permite consultar esta página sin descargar el instalador.
2. Necesitas Android 14 o superior, kernel ARM64, compatibilidad con aplicaciones ARM de 32 bits y unos 10 GiB disponibles. Para conservar una instalación anterior, guarda antes una copia externa verificada de la configuración y de Matter.
3. Pulsa **Descargar en este dispositivo**. Hogar descarga [casa-server.apk de GitHub Releases](https://github.com/cpsaul-dev/home-assistant-tv/releases/download/casa-server-v0.2.19/casa-server.apk) (923 MiB). La versión 0.2.19 incluye Home Assistant Core 2026.12.2, Matter y Shroot. No requiere root ni Shizuku. Hogar comprueba el tamaño y SHA-256. Mantén abierta la pantalla hasta que termine.
4. Pulsa **Instalar Casa Server**. Si Android lo pide, permite temporalmente instalar desde Hogar y confirma la instalación. Puedes retirar el permiso después. Abre Casa Server desde Hogar.
5. Elige **Servidor → Iniciar servidor**. Espera al primer arranque, abre **Servidor → Abrir Home Assistant** y crea tu cuenta de propietario. Regresa al panel de Casa Server y pulsa **Vincular con Hogar**. Se devuelve el puerto local. Inicia sesión en Hogar.
6. Si abriste Casa Server por separado, vuelve a Hogar y elige la conexión existente. Mantén el Streamer encendido y conectado. Para otros equipos configura HTTPS antes de iniciar sesión.

[Proyecto en GitHub](https://github.com/cpsaul-dev/home-assistant-tv) · [Versión y suma de verificación](https://github.com/cpsaul-dev/home-assistant-tv/releases/tag/casa-server-v0.2.19) · [Privacidad](privacidad.md)

## Bienvenida en el móvil

Capturas de Hogar 0.3.93 con Android en inglés. En el teléfono se muestran las instrucciones para instalar el servidor en el Streamer.

| Bienvenida | Ya tengo servidor | Necesito uno | Privacidad |
| --- | --- | --- | --- |
| ![Inicio](pruebas/hogar-demo/welcome.png) | ![Conexión](pruebas/hogar-demo/existing.png) | ![Instalación](pruebas/hogar-demo/install.png) | ![Acerca de](pruebas/hogar-demo/about.png) |
