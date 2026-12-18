# Flujo de la cerradura en Hogar y Home Assistant

La automatización se guarda en Home Assistant con un identificador y tres bloques editables. En Hogar aparecen como **Cuándo**, **Solo si** y **Entonces**. Desde los detalles de la automatización en Hogar, **Ver traza en Home Assistant** abre la vista de trazas en el navegador. En Home Assistant se puede abrir la misma regla en **Ajustes → Automatizaciones y escenas** y revisar su ejecución en **Trazas**.

| Entrada en Hogar | Disparador y condiciones | Resultado observable |
| --- | --- | --- |
| Proximidad Bluetooth | Dentro de la zona Casa, Hogar usa el reconocimiento de actividad de Android con el permiso de actividad física. Un evento reciente de inicio de marcha o una estimación reciente de que el usuario camina activa una búsqueda BLE de ocho segundos. Si sigue detectando marcha y la señal sube al menos 4 dB o está a 8 dB del umbral o por encima, mantiene la búsqueda hasta seis segundos más, una sola vez. Después descansa al menos cinco segundos. Cada ventana necesita una nueva estimación de movimiento. Las estimaciones ambiguas no interrumpen la búsqueda. Si Android detecta que el usuario se detiene, se cierra la ventana después de conceder al escáner hasta cuatro segundos desde el comienzo para recibir la señal. Al salir de Casa se desactiva el reconocimiento de actividad de Hogar, se cancela la búsqueda y se retira el aviso. Dos lecturas fuertes de la señal calibrada confirman la cercanía. Dos lecturas consecutivas más de 8 dB por debajo del umbral o una presencia caducada permiten reconocer otra visita sin esperar un minuto. Los eventos se reciben en segundo plano, también con el móvil bloqueado. Al tocarlo, Hogar comprueba la biometría. Si la lectura caducó durante ese paso, busca brevemente la misma señal y exige dos lecturas suficientes dentro de Casa antes de enviar el evento. Envía el evento `hogar_proximidad_confirmada` con el identificador de la cerradura, `arrival_zone: zone.home`, `walking_detected: true`, `ble_nearby: true` y `biometric_confirmed: true`. Los disparadores nuevos filtran esos campos además del identificador. `walking_detected` se refiere al movimiento que activó la búsqueda BLE. El usuario puede detenerse para tocar el aviso y confirmar la huella. Las reglas anteriores que filtran por identificador siguen recibiendo el evento. Home Assistant evalúa las condiciones de la automatización. | La traza muestra el evento y el punto en que la regla continuó o se detuvo. La aceptación del evento indica recepción por Home Assistant. |
| NFC | Hogar autentica la solicitud NFC. Para una etiqueta cuyo destino final controla Home Assistant, la confirmación incluye el deslizador y el botón. Las reglas con disparador de etiqueta reciben `tag_scanned` y Home Assistant evalúa sus condiciones. | La traza identifica el disparador de etiqueta. Si se cancela antes de enviar el evento, ese intento queda en el móvil. |
| Ejecutar automatización en Hogar | Hogar solicita `automation.trigger` con `skip_condition: false`. Home Assistant evalúa las condiciones de la regla antes de ejecutar sus acciones. | La traza corresponde a una ejecución solicitada manualmente. El editor de Home Assistant también ofrece **Ejecutar acciones**, que omite las condiciones de la regla. |
| Tarjeta y acción rápida de la cerradura | Son órdenes directas al dispositivo. En el móvil, desbloquear y abrir pasan por la biometría. Cuando falta proximidad reciente, hay que deslizar la barra hasta el final y pulsar el botón de apertura. Si la comprobación de ubicación está activada, una lectura imprecisa o fuera de la zona también requiere ese paso. | Se comprueba el estado de la entidad. La orden directa se refleja en la actividad de la cerradura y carece de una traza de automatización de Hogar. |

## Confirmación y consumo de batería

En el móvil, la comprobación a distancia caduca a los 30 segundos y se cierra al salir de Hogar. Completar el recorrido de la barra habilita el botón. La orden se envía al pulsarlo. Una automatización opaca, como una que llama a un script, pasa por esta confirmación al ejecutarse desde el móvil.

Hogar registra la zona de casa de Home Assistant en Android. Dentro de la ventana de llegada usa un escaneo BLE de bajo consumo filtrado por la dirección calibrada de la cerradura. Al salir de la zona o caducar la ventana, Hogar deja de aceptar las lecturas y detiene el escaneo. El aviso caduca si se pierde la señal fuerte. La ubicación se consulta cuando se decide sobre una orden con proximidad Bluetooth reciente y la comprobación de ubicación está activada. Home Assistant sigue evaluando sus propios disparadores y condiciones aunque Hogar esté cerrado. Hogar reutiliza durante un minuto la clasificación de las automatizaciones y abre las trazas bajo demanda. Después de una orden directa, consulta solo la entidad de la cerradura hasta que confirme el estado o venza el plazo.

## Acciones

| Acción | Servicio en Home Assistant | Estado que confirma Hogar en el control directo |
| --- | --- | --- |
| Bloquear | `lock.lock` | `locked` |
| Desbloquear | `lock.unlock` | `unlocked` |
| Abrir puerta | `lock.open` si la entidad ofrece apertura del pestillo | `open` |
| Desbloquear y abrir | `lock.open`, identificado como acción combinada en la regla | `open` |

La acción combinada envía una sola orden de apertura. Su comportamiento mecánico depende de la integración. Si la entidad solo informa `unlocked`, Hogar puede confirmar el desbloqueo. La apertura del pestillo requiere una lectura `open` para quedar confirmada en la app.

## Cómo leer el resultado

1. **Cuándo** identifica el evento, la etiqueta, el cambio de estado u otro disparador configurado.
2. **Solo si** muestra si las condiciones permitieron continuar. Una condición que falla detiene la regla antes de sus acciones.
3. **Entonces** muestra los servicios ejecutados y los errores de ejecución.
4. **Actividad de la cerradura** permite contrastar la hora de la traza con el cambio de estado informado por el dispositivo.

Home Assistant controla la evaluación de condiciones y conserva las trazas. Hogar conserva la calibración Bluetooth y la confirmación biométrica en el móvil. Una automatización anterior con una condición independiente sobre un localizador de Companion sigue dependiendo de ese localizador. Para prescindir de él, comprueba primero en Trazas que el móvil actualizado envía los campos de llegada y después configura la regla para filtrarlos, manteniendo las otras condiciones.

[Disparadores](https://www.home-assistant.io/docs/automation/trigger/) · [Condiciones](https://www.home-assistant.io/docs/automation/condition/) · [Trazas](https://www.home-assistant.io/docs/automation/testing/)

### Condición de movimiento en Home Assistant

Para una automatización existente con varios disparadores, añadir esta condición junto a las actuales. Se aplica solo al evento de proximidad de Hogar, y deja pasar los demás disparadores para que sigan sujetos a sus condiciones existentes.

```yaml
- alias: "Proximidad de Hogar · movimiento detectado"
  condition: template
  value_template: >-
    {{ trigger is not defined
       or trigger.platform | default('') != 'event'
       or trigger.event.event_type != 'hogar_proximidad_confirmada'
       or trigger.event.data.get('walking_detected') is sameas true }}
```

Hogar 0.3.71 incluye el dato de movimiento. Un aviso originado por versiones anteriores no satisface esta condición.

### Reutilizar las condiciones en Hogar

En «Solo si», añadir «Hogar detectó movimiento» o «Hogar confirmó Casa, cercanía y huella». Ambas plantillas se guardan en la automatización de Home Assistant y requieren el evento del disparador de proximidad Bluetooth de Hogar. Tocar una condición para editarla o quitarla. El permiso de actividad física queda accesible desde Ajustes de Hogar y desde el disparador de proximidad cuando falta.

### Ajustar la distancia del aviso

En Ajustes de Hogar, abre «Aviso al acercarme» y «Ajustar distancia del aviso». Mide la señal guardada junto a la puerta y en el punto donde el aviso debe seguir oculto. Hogar propone un umbral cuando las lecturas permiten distinguir ambos puntos. Al guardar, cambia solo el umbral y se descarta la lectura anterior. La confirmación biométrica y las condiciones de Home Assistant siguen aplicándose.

### Detector físico de pasos

Dentro de «Aviso al acercarme», el modo opcional «Detector físico de pasos» usa el sensor de pasos que puede despertar el teléfono. Android muestra un indicador silencioso mientras el servicio está activo en Casa. Cada paso puede iniciar una ventana breve de Bluetooth. El servicio se detiene al salir de la zona o desactivar el modo. El aviso de puerta sigue dependiendo de la señal calibrada y el umbral guardado. La huella y las condiciones de la automatización siguen siendo obligatorias.


### Gestión desde Home Assistant en Hogar 0.3.97

El aviso de cercanía es local. No requiere que el servidor responda ni que ntfy o FCM entreguen un mensaje. Hogar verifica la zona y exige evidencia de marcha y presencia BLE de los últimos 15 segundos para entregar el evento tras la huella. El envío se hace en un hilo de trabajo por HTTPS mientras la pantalla de confirmación sigue activa. Si se pierde la conexión o caduca la evidencia, no se deja una apertura en cola. Los eventos de entrada y salida de Casa solicitan ejecución prioritaria en segundo plano desde Android 12.

En una cerradura vinculada a automatizaciones, al volver a Hogar se consulta el catálogo con un intervalo mínimo de 30 segundos. Guardar o cambiar la activación de una regla desde Hogar fuerza la comprobación. Se busca un disparador de evento habilitado para la cerradura concreta en alguna automatización activa. Si no queda ninguno, se pausa la detección conservando la calibración. Una lectura fallida del catálogo mantiene el último estado conocido. Las reglas con disparadores indirectos o sin identificador de cerradura quedan fuera de esta detección. La pausa no convierte el aviso en una apertura directa. Los cambios externos pueden tardar hasta la siguiente sincronización. No afecta al modo de aviso local independiente.

En Ajustes → Avisos y permisos → Aviso al acercarme se muestran los tiempos en milisegundos desde el movimiento al inicio de la búsqueda, hasta la primera señal y desde esa señal hasta publicar el aviso en Android. Un guion indica que falta la medición. Solo se conserva la última búsqueda en memoria. Android puede tardar más en presentar el aviso en pantalla.
