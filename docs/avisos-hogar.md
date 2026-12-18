# Avisos de Hogar

Hogar 0.3.96 y Casa Server 0.2.21 incorporan un canal opcional de avisos de automatizaciones. El APK de actualización del servidor necesita una instalación ya inicializada. Conserva una copia de seguridad antes de actualizar. El instalador completo anterior necesita esta actualización para ofrecer avisos.

## Configuración

1. En Casa Server abre **Notificaciones → Activar y reiniciar**. La primera activación añade el componente casa_ntfy y su entrada a configuration.yaml. Guarda una copia previa en .casa-before-ntfy.yaml y respeta componentes ajenos. El componente se mantiene inactivo si desactivas el servicio.
2. En Hogar abre la vivienda conectada mediante HTTPS. Al detectar el servicio, Hogar ofrece la vinculación. También puedes abrir **Ajustes → Avisos y permisos → Avisos de Casa Server**. Elige un proveedor y concede el permiso de notificaciones. Cada móvil hace su elección.
3. En **ntfy · Recomendado** el móvil abre un WebSocket seguro con Home Assistant usando su sesión existente. El servidor accede a ntfy mediante un socket Unix privado. El túnel habitual es suficiente. El indicador silencioso tiene un canal de Android separado. La prueba de Casa Server envía un aviso genérico a las conexiones ntfy activas. La cifra de conexiones refleja suscripciones abiertas, no una lista histórica.
4. En Home Assistant añade la acción **casa_ntfy.send**. Usa el identificador de usuario que muestra Hogar en el ajuste de avisos. Prueba con un texto sin datos privados.

```yaml
action: casa_ntfy.send
data:
  user_id: "SUSTITUIR_POR_EL_ID_DEL_USUARIO_DE_HOME_ASSISTANT"
  message: "Has salido de casa y quedan luces encendidas."
```

El disparador y las condiciones pertenecen a la automatización. La acción envía un aviso informativo a los móviles de esa cuenta. Las automatizaciones actuales y la actualización de tarjetas siguen su propio flujo. Los avisos ntfy son en directo y no tienen cola de reenvío. Si el móvil está desconectado podría perderlos. No utilices estos avisos como único sistema de seguridad.

## Firebase Cloud Messaging · Para expertos

En un proyecto de Firebase propio registra la aplicación Android **org.homeruntime.tv**, habilita la API HTTP v1 de FCM y descarga google-services.json. Crea una cuenta de servicio con los permisos mínimos de envío en ese proyecto. Mantén su clave JSON fuera de repositorios, chats y carpetas públicas.

En Casa Server, con Notificaciones activo, elige Firebase e importa primero la configuración Android y luego la clave de la cuenta de servicio mediante el selector de archivos de Android. Se requiere un selector de documentos compatible en el televisor. Elimina las copias temporales que hayas llevado al dispositivo. La sustitución de la clave borra las vinculaciones FCM anteriores. Vuelve a elegir FCM en cada móvil. Para cambiar de proyecto selecciona Desactivar avisos, cierra el proceso de Hogar, vuelve a abrirlo y elige el nuevo proyecto. Solo se admite un proyecto predeterminado por proceso.

Se necesitan servicios de Google compatibles. El máximo actual es de 64 registros. La cuenta de servicio se utiliza en Casa Server. Google recibe una referencia aleatoria. El móvil consulta el mensaje por HTTPS durante 90 segundos. Para probar FCM ejecuta la acción desde Home Assistant. El botón de prueba del servidor corresponde a ntfy. FCM puede ahorrar consumo en el móvil al evitar una conexión adicional de Hogar para estas alertas. Otros servicios como Ring siguen funcionando por separado.

## Interfono Ring

Activa las llamadas en Ajustes → Integraciones → Ring. Con los avisos de Casa Server activos, Hogar intenta vincular esa entidad a la cuenta. El componente de Home Assistant comprueba permisos de lectura y acepta eventos recientes de tipo ring o ding de la integración Ring. La vinculación es un servicio del componente, no crea una automatización editable.

Cada móvil comprueba que una prueba llegue por su canal en diez segundos antes de retirar la escucha independiente de Ring. Para ntfy la comprobación se repite al reconectar. Para FCM la confirmación dura hasta 24 horas y se vuelve a comprobar al reabrir Hogar. Si no se confirma la vinculación, se conserva la escucha directa cuando Android lo permite. Una interrupción de red, las restricciones de segundo plano o los retrasos de entrega aún pueden impedir recibir una llamada. Revisa los permisos de pantalla completa, sonido y notificaciones. El aviso caduca a los 45 segundos, no activa el micrófono ni abre la puerta. Contestar y abrir conservan sus propios controles.

## Diagnóstico técnico

Las compilaciones sin CASA_SENTRY_DSN carecen de destino de envío. Para preparar una compilación con Sentry se usa únicamente el DSN público HTTPS en el entorno de compilación de ambos paquetes. Nunca incluyas un token de administración. Antes de distribuirla configura el tratamiento de IP, la retención y la región, actualiza el aviso de privacidad y verifica el envío en un proyecto de pruebas. Cada usuario debe activar el envío en Diagnóstico. Solo se remiten los códigos de fallo previstos. No es un capturador general de excepciones.
