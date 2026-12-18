# Diagnóstico y notificaciones

## Cliente 0.3.94

El registro técnico local está activo inicialmente. El control de Diagnóstico detiene el registro y borra los eventos. La exportación y el envío son manuales. La política describe el contenido y los destinatarios. El control local no autoriza la transmisión automática.

## Criterios de diseño del servicio común

El único servicio común previsto para errores técnicos es Sentry. Cada instalación gestionará por separado su proveedor de avisos (Firebase o ntfy) y custodiará en su servidor las credenciales de envío.

Para Sentry, limitar el informe a versión, nivel de Android, código de error y nombres de funciones del cliente. Excluir mensajes libres, registros completos, identificadores persistentes, direcciones, tokens, nombres, entidades, ubicaciones, acciones, capturas, audio y trazas de red. Deshabilitar analíticas de uso y grabación de sesiones. Verificar lo que realmente recibe el servicio con datos simulados antes de activar la integración.

Documentar destinatario, tratamiento de IP, región, conservación, fundamento del tratamiento y mecanismo de baja antes de publicar. Se desea poder desactivar el envío en Privacidad. Si se basa en consentimiento, exigir una elección afirmativa previa. No interpretar la preferencia del registro local como consentimiento.

## Evaluación 0.3.95

Se conserva la presentación de Ajustes y el panel compacto NordicPanel. La tarjeta Notificaciones de Casa Server reutiliza tile y showMenu. El usuario puede elegir ntfy, configurar Firebase, ver su estado o desactivar el canal. El aviso del servicio silencioso tiene su propio canal. La recepción visual se verificó en el emulador de teléfono con datos sintéticos. Falta validar en TV el foco y el acceso al selector de archivos. El transporte de Sentry admite un DSN de compilación con autorización independiente y no está configurado en los APK distribuidos.
