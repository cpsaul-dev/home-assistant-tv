# Llamadas de Ring Intercom Audio · Hogar 0.3.84

La adaptación experimental parte de [ring-intercom-video](https://github.com/cmos486/ring-intercom-video/tree/aff35327cc4b7fe216848fa4b1c420d995b78c81), Apache 2.0. Usa la sesión de la integración oficial Ring y la nube de Ring. El modelo admitido es `intercom_handset_audio`.

## Servidor

Con la integración oficial Ring operativa, compila el instalador de Casa Server con `CASA_RING_AUDIO=1`. Solo esta variante lleva el componente. En el primer inicio copia los archivos en `custom_components/ring_intercom_camera`, guarda una copia privada `.casa-before-ring.yaml` y añade la clave `ring_intercom_camera:` una sola vez. También se puede instalar manualmente copiando esa carpeta y añadiendo la clave al YAML. Reinicia Core. En Estados comprueba que la entidad de cámara tenga `audio_only: true` y `ring_event` apunte al timbre correcto. La plataforma de cámara aporta la señalización WebRTC de Home Assistant. El canal solo ofrece audio.

Para retirarlo, desactiva las llamadas en cada móvil, quita únicamente la clave añadida del YAML, retira la carpeta y reinicia Core. Conserva el marcador de copia para evitar reinstalaciones. La copia contiene configuración privada y puede estar desactualizada.

## Teléfono

Conecta Hogar por HTTPS. En Interfono → Llamadas del interfono → Recibir llamadas, permite micrófono y notificaciones. Habilita los avisos en la pantalla de bloqueo y permite ejecución en segundo plano si el fabricante la restringe. Se supervisa un timbre por teléfono. Un servicio con indicador permanente mantiene la suscripción WSS y reintenta tras desconexiones. El sistema puede retrasar la entrega durante el ahorro de energía. Desactivar llamadas detiene la suscripción.

Al contestar, la actividad visible abre audio WebRTC y lo cierra al colgar, salir o superar el límite de cinco minutos. Rechazar descarta el aviso local. «Abrir portal» requiere una huella registrada en Android incluso tras desbloquear el teléfono. Esta comprobación protege las acciones de Hogar. Los permisos de otros clientes de Home Assistant y Ring se administran por separado. La aplicación oficial queda disponible como alternativa.
