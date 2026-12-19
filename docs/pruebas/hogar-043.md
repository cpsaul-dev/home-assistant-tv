# Hogar 0.4.3 · Reconexión y avisos

Referencia de Inicio y Avisos de Home Assistant en 0.4.2. Se conservan el indicador verde, las tarjetas en caché, las acciones y la selección del proveedor. En móvil con Firebase y llamadas activadas, el panel de avisos muestra una advertencia en español o inglés si falta verificar Ring. El usuario puede volver a la entrega directa.

| Criterio observable | Prueba | Resultado | Evidencia |
| --- | --- | --- | --- |
| Firebase sin escuchas persistentes incluso con prueba caducada | JVM | Pasa | ForegroundDeliveryTest |
| Canales alternativos y respaldo de ntfy | JVM | Pasa | ForegroundDeliveryTest |
| Pausa durante la renovación de credenciales | JVM | Pasa | ForegroundDeliveryTest |
| APK de distribución y recursos | Gradle | Pasa | 86 pruebas, lint sin incidencias |
| Entrega con pantalla bloqueada, llamada y reconexión entre redes | Honor | Pendiente | Requiere móvil con FCM vinculado y timbre |
| Indicador durante la carga y aviso con letra grande en ambos temas | Móvil y tablet | Pendiente | Sin verificación visual |
