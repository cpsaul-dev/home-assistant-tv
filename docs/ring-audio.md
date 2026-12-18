# Llamadas de Ring Intercom Audio · Hogar 0.3.92

La adaptación experimental parte de [ring-intercom-video](https://github.com/cmos486/ring-intercom-video/tree/aff35327cc4b7fe216848fa4b1c420d995b78c81), Apache 2.0. Usa la sesión de la integración oficial Ring y la nube de Ring. El modelo admitido es `intercom_handset_audio`.

## Servidor

Con la integración oficial Ring operativa, compila el instalador de Casa Server con `CASA_RING_AUDIO=1`. Solo esta variante lleva el componente. En el primer inicio copia los archivos en `custom_components/ring_intercom_camera`, guarda una copia privada `.casa-before-ring.yaml` y añade la clave `ring_intercom_camera:` una sola vez. También se puede instalar manualmente copiando esa carpeta y añadiendo la clave al YAML. Reinicia Core. En Estados comprueba que la entidad de cámara tenga `audio_only: true` y `ring_event` apunte al timbre correcto. La plataforma de cámara aporta la señalización WebRTC de Home Assistant. El canal solo ofrece audio.

Para retirarlo, desactiva las llamadas en cada móvil, quita únicamente la clave añadida del YAML, retira la carpeta y reinicia Core. Conserva el marcador de copia para evitar reinstalaciones. La copia contiene configuración privada y puede estar desactualizada.

## Teléfono

Conecta Hogar por HTTPS. En Ajustes → Integraciones → Ring activa Recibir llamadas y concede el permiso de notificaciones. Permite el micrófono al iniciar audio. En Android 14 o superior puedes revisar el acceso a pantalla completa desde el mismo menú. Habilita los avisos en la pantalla de bloqueo y permite ejecución en segundo plano si el fabricante la restringe. Se supervisa un timbre por teléfono. Un servicio con indicador permanente mantiene la suscripción WSS y reintenta tras desconexiones. El sistema puede retrasar la entrega durante el ahorro de energía. Desactivar llamadas detiene la suscripción.

El aviso de llamada dura hasta 45 segundos desde el timbre. Hogar solicita a Android que repita el tono. Se respetan los ajustes de sonido y las restricciones del sistema. Con el teléfono bloqueado se solicita pantalla completa. Si falta ese permiso, la notificación ofrece Contestar y Rechazar.

Al contestar, la actividad visible abre audio WebRTC y lo cierra al colgar, salir o superar el límite de cinco minutos. Rechazar descarta el aviso local. En Android 11 o posterior, «Abrir puerta» y la acción rápida del interfono utilizan la misma solicitud de biometría fuerte del sistema que la cerradura. Puede usarse la huella u otro método de clase 3. Desbloquear el móvil o introducir su PIN no autoriza la apertura. En versiones anteriores la llamada conserva el lector de huellas clásico. Esta comprobación protege las acciones de Hogar. Los permisos de otros clientes de Home Assistant y Ring se administran por separado. La aplicación oficial queda disponible como alternativa.

## Mejorar voz · 0.3.86

Durante la conversación, «Mejorar voz» aparece debajo de la salida de sonido y antes de «Abrir puerta». Usa el mismo botón de la ficha y muestra su estado en texto. Se activa por defecto y recuerda la elección localmente. Al desactivarlo se recupera el audio directo. Si el motor de audio falla, la llamada conserva el sonido original e indica que la mejora no está disponible.

La página local de WebRTC analiza el espectro entrante cuatro veces por segundo. Busca máximos entre 30 Hz y 8 kHz, estima su frecuencia entre los puntos de la FFT y exige siete lecturas estables para tonos aislados nuevos. Para interferencias de red admite cuatro lecturas si hay al menos tres armónicos impares de 50 o 60 Hz, con dos consecutivos y evidencia en graves y agudos. Conserva los cortes durante interrupciones breves. Descarta grupos de armónicos compatibles con vocales, incluso con fundamental ausente. Asigna hasta seis filtros estrechos a los tonos confirmados. Un tono de voz sostenido que parezca una interferencia o que coincida con ella puede verse afectado. Usa el botón para comparar con el audio directo. Las bandas se liberan de forma gradual cuando desaparece el tono. También reduce graves, suaviza agudos y comprime picos de volumen. El detector no conserva grabaciones ni transmite mediciones. La pista de micrófono, la acción de apertura y los permisos se mantienen separados.

La prueba reproducible del detector se ejecuta con `node --test runtime/app/src/test/js/ring-voice.test.mjs`.

## Calibración del interfono · 0.3.87

En el móvil abre Ajustes → Integraciones → Ring → Ajustar audio. Con el zumbido presente, pulsa «Calibrar interferencia» y evita hablar durante los cinco segundos de medición. La sesión solicita únicamente recepción de audio al portero. Se muestran hasta seis frecuencias en Hz si la señal es estable. Cuando no se encuentra ninguna se mantiene el ajuste anterior.

Compara el sonido original con el filtrado durante los 30 segundos de escucha. Prueba Suave, Normal o Intensa y pulsa «Guardar calibración». El móvil guarda el nivel y las frecuencias por conexión y timbre. Guardar activa Mejorar voz. Para deshacerlo, pulsa «Restablecer ajustes» y luego «Guardar calibración».

Los tonos guardados necesitan tres lecturas coincidentes antes de atenuarse. Los tonos nuevos se siguen detectando automáticamente. Un detector de tonos no separa por completo la voz de cualquier ruido. Reduce la intensidad si el habla se oye artificial.

## Muestra de diagnóstico · 0.3.88

En Ajustes → Integraciones → Ring → Ajustar audio → Diagnóstico de audio, pulsa «Grabar muestra (5 s)» cuando se oiga el ruido y nadie esté hablando. Se abre una sesión de solo recepción sin micrófono. La muestra contiene el sonido que llega del portero antes de los filtros de Hogar, incluida cualquier voz del portal. Salir a segundo plano interrumpe una grabación en curso.

«Escuchar muestra» permite comprobarla antes de exportar. «Guardar WAV» abre el selector de Android. Elige Descargas y adjunta interfono.wav manualmente si quieres compartirlo. El formato es PCM mono de 16 bits a 48 kHz. «Eliminar muestra» descarta la muestra en memoria. Al cerrar la pantalla también se descarta. Las copias exportadas se eliminan por separado desde Archivos.

## Ruido entre frases · 0.3.90

Cuando hay al menos tres filtros activos de interferencia eléctrica, la aplicación estima el nivel de fondo de los últimos 2,4 segundos. Entre frases puede reducirlo hasta 4, 9 o 14 dB según la intensidad elegida. La salida recibe 24 ms de retardo adicional con Mejorar voz para reaccionar a los cambios de nivel. Si se suspenden las mediciones, la ganancia vuelve automáticamente a su valor normal. Esta reducción puede afectar a voces muy bajas. Durante la llamada se puede alternar Mejorar voz para comparar.

## Reducción por bandas · 0.3.91

Mejorar voz usa un procesador local de audio entrante en ring-bands.js. Aprende el ruido de los intervalos de baja energía en cada llamada. Analiza ventanas de 1024 muestras con salto de 256 y limita los golpes por separado por debajo de 380 Hz, de 380 a 800 Hz, de 800 a 5000 Hz y por encima de 5000 Hz. A 48 kHz el procesador añade unos 21 ms. Los niveles Suave, Normal e Intensa conservan la selección guardada y ajustan la reducción y los límites. Si se oye una voz débil, conviene probar Suave. El análisis se reinicia al desactivar y volver a activar la mejora.

Si WebView no admite el procesador, se utiliza la reducción entre frases anterior. La calibración continúa midiendo la entrada original. Grabar muestra sigue usando la pista entrante sin filtros. El perfil espectral de la llamada permanece en memoria y se descarta al cerrarla.

«Conexión del interfono» muestra el servicio en espera y «Llamadas del interfono» avisa al llamar. Si prefieres ocultar el indicador, cambia solo el primer canal en Android.

La comprobación al abrir usa la zona `zone.home` del servidor actual. Con ubicación activada se exige una lectura de red sin marcar como simulada, de hasta 15 segundos, y que la distancia al centro más dos veces la precisión declarada sea inferior al radio. La espera máxima es de cuatro segundos. Ante incertidumbre, desliza antes de la biometría. Esto estima presencia en la zona, sin determinar si estás junto a la puerta.
