# Hogar 0.4.4 · Luces al salir de Casa

En 0.4.3 el aviso solo ofrecía apagar. Se mantienen el canal de automatizaciones de ubicación, la pregunta y el número de luces. Android presenta dos respuestas en el aviso expandido. El teléfono necesita permisos de ubicación en segundo plano y notificaciones. Esta automatización usa una suscripción temporal a hogar_aviso_luces y no necesita Firebase.

Solo la aprobación explícita para la salida actual genera hogar_accion_aviso. En Android 12 o superior requiere desbloquear el teléfono. Negarse o descartar invalida la pregunta localmente. Home Assistant sigue esperando hasta el límite de su automatización. El aviso del cliente caduca en cuatro minutos y al volver a Casa se cancela.

| Criterio | Prueba | Resultado |
| --- | --- | --- |
| Aceptar, rechazar y descartar respuestas antiguas | LightsReplyTest | Pasa |
| Compilación, 88 pruebas y lint | Gradle | Pasa |
| Aviso expandido y respuesta en pantalla bloqueada, español e inglés | Honor | Pendiente |
| Confirmar y comprobar las luces que siguen encendidas | Instalación real | Pendiente, sin actuar sobre dispositivos |
