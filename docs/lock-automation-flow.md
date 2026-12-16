# Flujo de la cerradura en Hogar y Home Assistant

La automatización se guarda en Home Assistant con un identificador y tres bloques editables. En Hogar aparecen como **Cuándo**, **Solo si** y **Entonces**. Desde los detalles de la automatización en Hogar, **Ver traza en Home Assistant** abre la vista de trazas en el navegador. En Home Assistant se puede abrir la misma regla en **Ajustes → Automatizaciones y escenas** y revisar su ejecución en **Trazas**.

| Entrada en Hogar | Disparador y condiciones | Resultado observable |
| --- | --- | --- |
| Proximidad Bluetooth | El móvil detecta la señal calibrada y ofrece un aviso. Al tocarlo, Hogar comprueba la biometría y que la lectura siga reciente. Envía el evento `hogar_proximidad_confirmada` con el identificador de la cerradura. La regla de Home Assistant filtra ese identificador y evalúa sus condiciones. | La traza muestra el evento y el punto en que la regla continuó o se detuvo. La aceptación del evento indica recepción por Home Assistant. |
| NFC | Hogar autentica la solicitud NFC. Para una etiqueta cuyo destino final controla Home Assistant, la confirmación incluye el deslizador y el botón. Las reglas con disparador de etiqueta reciben `tag_scanned` y Home Assistant evalúa sus condiciones. | La traza identifica el disparador de etiqueta. Si se cancela antes de enviar el evento, ese intento queda en el móvil. |
| Ejecutar automatización en Hogar | Hogar solicita `automation.trigger` con `skip_condition: false`. Home Assistant evalúa las condiciones de la regla antes de ejecutar sus acciones. | La traza corresponde a una ejecución solicitada manualmente. El editor de Home Assistant también ofrece **Ejecutar acciones**, que omite las condiciones de la regla. |
| Tarjeta y acción rápida de la cerradura | Son órdenes directas al dispositivo. En el móvil, desbloquear y abrir pasan por la biometría. Cuando falta proximidad reciente, hay que deslizar la barra hasta el final y pulsar el botón de apertura. Si la comprobación de ubicación está activada, una lectura imprecisa o fuera de la zona también requiere ese paso. | Se comprueba el estado de la entidad. La orden directa se refleja en la actividad de la cerradura y carece de una traza de automatización de Hogar. |

## Confirmación y consumo de batería

En el móvil, la comprobación a distancia caduca a los 30 segundos y se cierra al salir de Hogar. Completar el recorrido de la barra habilita el botón. La orden se envía al pulsarlo. Una automatización opaca, como una que llama a un script, pasa por esta confirmación al ejecutarse desde el móvil.

Android escucha la dirección Bluetooth calibrada con un escaneo de bajo consumo. La ubicación se consulta cuando se decide sobre una orden con proximidad Bluetooth reciente y la comprobación de ubicación está activada. Home Assistant sigue evaluando sus propios disparadores y condiciones aunque Hogar esté cerrado. Hogar reutiliza durante un minuto la clasificación de las automatizaciones y abre las trazas bajo demanda. Después de una orden directa, consulta solo la entidad de la cerradura hasta que confirme el estado o venza el plazo.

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

Home Assistant controla la evaluación de condiciones y conserva las trazas. Hogar conserva la calibración Bluetooth y la confirmación biométrica en el móvil.

[Disparadores](https://www.home-assistant.io/docs/automation/trigger/) · [Condiciones](https://www.home-assistant.io/docs/automation/condition/) · [Trazas](https://www.home-assistant.io/docs/automation/testing/)
