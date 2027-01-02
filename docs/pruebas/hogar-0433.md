# Hogar 0.4.33 · Avisos, ajustes y visibilidad

Referencia de diseño en docs/design/fichas-hogar.md. Ajustes usa controles de 48 dp mínimos y conserva las acciones. Los datos del teléfono pasan a Móvil y permisos. Dispositivos y Automatizaciones comparten títulos de 14 sp y estados de 13 sp. La llamada entrante usa una superficie clara opaca.

Firebase comprueba el enlace del timbre seleccionado antes de sustituir el canal anterior. La comprobación es técnica y no certifica el sonido. Una instalación que ya usaba Firebase sigue sin escuchas persistentes. Se puede repetir la comprobación seleccionando Firebase. Los errores transitorios de descarga admiten hasta tres reintentos según la red y la planificación de Android. La referencia vence en el servidor a los 90 segundos y las llamadas se descartan a los 45 segundos.

| Prueba | Resultado |
| --- | --- |
| 185 pruebas unitarias, compilación y lintVitalRelease | Pasa |
| Restricciones del registro parcial, reintentos y coincidencia de la prueba de Ring | Pasa en pruebas unitarias |
| Android API 37 bloqueado, inglés, 1080 × 2400, eventos inyectados tras la descarga | Aviso prioritario, Ring a pantalla completa, tono iniciado según Android, sin servicios de escucha |
| No molestar | Aviso de diagnóstico detectado en emulador |
| Caducidad | Se observó la retirada en la primera simulación. En la última ejecución se apagó el emulador con el aviso aún registrado |
| Honor, Firebase real, timbre y audibilidad física | Pendiente por falta del teléfono |
| Ajustes y automatizaciones con fuente grande, TV y pérdida de red real | Pendiente |
| lintDebug | 13 errores en líneas preexistentes de diagnósticos, recursos, dependencia, alarma y alineación. El control de publicación pasa |
