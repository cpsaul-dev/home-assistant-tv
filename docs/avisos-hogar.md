# Avisos de Hogar

## Prioridades y respuestas en Hogar 0.3.102

Cada móvil elige un proveedor. La vía directa funciona con Home Assistant y la integración Aplicación móvil. Para ntfy o Firebase, actualiza Casa Server a 0.2.22. Casa Server incluye el componente y el servidor ntfy. No instales una segunda copia. FCM puede entregar aunque ntfy esté desconectado. Ambos usan el mismo componente de Casa Server.

| Nivel | Canal Android | Entrega por FCM |
| --- | --- | --- |
| 1 | Mínima | Normal |
| 2 | Baja | Normal |
| 3 | Normal, valor por defecto | Normal |
| 4 | Alta | Alta |
| 5 | Urgente, vibración habilitada inicialmente | Alta |

Android permite ajustar los canales por separado. El nivel 5 no garantiza entrega inmediata ni anula el silencio o No molestar. El sistema decide cuánto contenido muestra bloqueado. Para responder desde la pantalla bloqueada, Android 12 o superior pide desbloquear antes de enviar el evento. En versiones anteriores, desbloquea antes de pulsar. La respuesta se invalida si cambias de proveedor o vivienda.

Con ntfy o Firebase usa la acción siguiente. En `channel` puedes poner `ntfy`, `fcm` o `auto` para enviar por ambas vías a las instalaciones del usuario. La acción `casa_ntfy.send` requiere permisos de administración. Para evitar duplicados, elige una vía cuando estés cambiando de proveedor.

```yaml
action: casa_ntfy.send
data:
  user_id: "SUSTITUIR_POR_EL_ID_DEL_USUARIO_DE_HOME_ASSISTANT"
  channel: auto
  priority: 4
  title: Hogar
  message: Prueba de entrega
  actions:
    - action: HOGAR_RECIBIDO
      title: Recibido
```

## Canal directo desde Hogar 0.3.101

1. Activa la integración Aplicación móvil (`mobile_app`) en Home Assistant y conecta Hogar mediante HTTPS. No hace falta instalar Companion.
2. En **Ajustes → Avisos y permisos → Avisos de Home Assistant**, selecciona **Home Assistant · Recomendado** y concede el permiso. Vuelve a entrar para comprobar la conexión y ver el nombre del móvil, por ejemplo «Hogar 1234abcd».
3. En Home Assistant busca la acción de notificación del dispositivo. Sustituye el identificador de ejemplo por el de tu instalación. Prueba primero con una regla que no controle dispositivos.

```yaml
action: notify.mobile_app_hogar_1234abcd
data:
  title: Hogar
  message: Prueba de entrega
  data:
    priority: 4
    actions:
      - action: HOGAR_RECIBIDO
        title: Recibido
```

Hogar confirma la publicación en Android, lo cual no acredita lectura. El canal requiere conexión, mantiene un indicador silencioso y reintenta conectarse tras una interrupción. Los avisos que se envían durante un corte pueden perderse. No hay reenvío automático por Firebase.

En los tres canales los botones admiten hasta tres respuestas simples con identificadores de letras ASCII, números, guiones y guiones bajos. Durante cinco minutos, con el móvil desbloqueado, cada botón puede enviar un evento `mobile_app_notification_action` con el campo `action`. Usa un identificador distinto por solicitud y comprueba el usuario y el contexto en el servidor. No utilices estas respuestas como autorización de apertura. No se admiten enlaces, respuestas de texto ni comandos remotos. Las acciones protegidas de Hogar mantienen su propio flujo.

### Migración gradual

La actualización conserva el proveedor elegido. Al cambiar al canal directo, ese móvil deja de recibir los avisos de `casa_ntfy.send`. Revisa y adapta las acciones de cada automatización a su destinatario. Prueba entrega, reconexión y respuestas antes de retirar una ruta. Puedes volver al proveedor anterior desde el mismo menú. Firebase conserva su canal de Casa Server y necesita el componente actual. Las reglas de llegada, NFC, luces al salir y las llamadas siguen sus propios mecanismos. No desinstales el componente mientras haya dependencias.


Hogar 0.3.96 y Casa Server 0.2.21 incorporan un canal opcional de avisos de automatizaciones. El APK de actualización del servidor necesita una instalación ya inicializada. Conserva una copia de seguridad antes de actualizar. El instalador completo anterior necesita esta actualización para ofrecer avisos.

## Compatibilidad con instalaciones anteriores

1. En Casa Server abre **Notificaciones → Activar y reiniciar**. La primera activación añade el componente casa_ntfy y su entrada a configuration.yaml. Guarda una copia previa en .casa-before-ntfy.yaml y respeta componentes ajenos. El componente se mantiene inactivo si desactivas el servicio.
2. En Hogar abre la vivienda conectada mediante HTTPS. Al detectar el servicio, Hogar ofrece la vinculación. También puedes abrir **Ajustes → Avisos y permisos → Avisos de Home Assistant**. Elige un proveedor y concede el permiso de notificaciones. Cada móvil hace su elección.
3. En **ntfy · Compatibilidad** el móvil abre un WebSocket seguro con Home Assistant usando su sesión existente. El servidor accede a ntfy mediante un socket Unix privado. El túnel habitual es suficiente. El indicador silencioso tiene un canal de Android separado. La prueba de Casa Server envía un aviso genérico a las conexiones ntfy activas. La cifra de conexiones refleja suscripciones abiertas, no una lista histórica.
4. En Home Assistant añade la acción **casa_ntfy.send**. Usa el identificador de usuario que muestra Hogar en el ajuste de avisos. Prueba con un texto sin datos privados.

```yaml
action: casa_ntfy.send
data:
  user_id: "SUSTITUIR_POR_EL_ID_DEL_USUARIO_DE_HOME_ASSISTANT"
  message: "Has salido de casa y quedan luces encendidas."
```

El disparador y las condiciones pertenecen a la automatización. Este ejemplo sin botones envía un aviso informativo a los móviles de esa cuenta. Las automatizaciones actuales y la actualización de tarjetas siguen su propio flujo. Los avisos ntfy son en directo y no tienen cola de reenvío. Si el móvil está desconectado podría perderlos. No utilices estos avisos como único sistema de seguridad.

## Firebase Cloud Messaging · Para expertos

En un proyecto de Firebase propio registra la aplicación Android **org.homeruntime.tv**, habilita la API HTTP v1 de FCM y descarga google-services.json. Crea una cuenta de servicio con los permisos mínimos de envío en ese proyecto. Mantén su clave JSON fuera de repositorios, chats y carpetas públicas.

En Casa Server, con Notificaciones activo, elige Firebase e importa primero la configuración Android y luego la clave de la cuenta de servicio mediante el selector de archivos de Android. Se requiere un selector de documentos compatible en el televisor. Elimina las copias temporales que hayas llevado al dispositivo. La sustitución de la clave borra las vinculaciones FCM anteriores. Vuelve a elegir FCM en cada móvil. Para cambiar de proyecto selecciona Desactivar avisos, cierra el proceso de Hogar, vuelve a abrirlo y elige el nuevo proyecto. Solo se admite un proyecto predeterminado por proceso.

Se necesitan servicios de Google compatibles. El máximo actual es de 64 registros. La cuenta de servicio se utiliza en Casa Server. Google recibe una referencia aleatoria. El móvil consulta el mensaje por HTTPS durante 90 segundos. Para probar FCM ejecuta la acción desde Home Assistant. El botón de prueba del servidor corresponde a ntfy. Desde Hogar 0.4.3, al seleccionar Firebase, el móvil recibe los avisos y timbres en segundo plano sin una escucha permanente de Hogar. Al volver al panel, Hogar abre la suscripción y consulta los estados en paralelo. El punto verde indica que Home Assistant ha confirmado la suscripción o ha respondido a la consulta. Las tarjetas pueden mostrar los datos anteriores hasta que llegue la actualización. La selección de proveedor se conserva al actualizar.

## Interfono Ring

Activa las llamadas en Ajustes → Integraciones → Ring. En el canal directo de mobile_app, Ring conserva la escucha independiente de Hogar. Con ntfy o Firebase activos, Hogar intenta vincular esa entidad a la cuenta. El componente de Home Assistant comprueba permisos de lectura y acepta eventos recientes de tipo ring o ding de la integración Ring. La vinculación es un servicio del componente, no crea una automatización editable.

Con ntfy se mantiene la escucha directa hasta verificar la entrega al reconectar. Con Firebase se utiliza exclusivamente FCM para los avisos del interfono. Hogar espera la prueba durante diez segundos y conserva la verificación hasta 24 horas. Si caduca, vuelve a comprobarla al abrir Hogar. Comprueba en Avisos de Home Assistant si hay una advertencia y prueba el timbre con el teléfono bloqueado. Si la entrega falla, puedes elegir el canal directo. Una interrupción de red, las restricciones de segundo plano o los retrasos de entrega aún pueden impedir recibir una llamada. Revisa los permisos de pantalla completa, sonido y notificaciones. El aviso caduca a los 45 segundos, no activa el micrófono ni abre la puerta. Contestar y abrir conservan sus propios controles.

## Diagnóstico técnico

Las compilaciones sin CASA_SENTRY_DSN carecen de destino de envío. Para preparar una compilación con Sentry se usa únicamente el DSN público HTTPS en el entorno de compilación de ambos paquetes. Nunca incluyas un token de administración. Antes de distribuirla configura el tratamiento de IP, la retención y la región, actualiza el aviso de privacidad y verifica el envío en un proyecto de pruebas. En el primer inicio normal con destino configurado se pide consentimiento por aplicación. Solo Compartir lo activa. Se puede cambiar en Ajustes → Privacidad de Hogar o en Privacidad del panel de Casa Server. Antes de publicar comprueba la región UE, retención de 30 días y descarte de IP en el proyecto de Sentry. Si las condiciones cambian, actualiza ambos avisos y la versión del consentimiento. Solo se remiten los códigos de fallo previstos. No es un capturador general de excepciones.
