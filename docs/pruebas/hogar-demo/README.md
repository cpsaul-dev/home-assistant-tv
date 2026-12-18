# Laboratorio de tarjetas de Hogar

La [captura de estados](entidades.json) contiene 126 entidades en 40 dominios de Home Assistant Core 2026.12.2. La integración Demo registra los dispositivos en una instalación de prueba. Los identificadores y nombres proceden de esa integración. El JSON es una muestra para pruebas, no se importa en el servidor doméstico.

## Repetir la sesión

1. Crea una instalación temporal de Home Assistant Core con Python 3.14. Instala Home Assistant 2026.12.2 y NumPy. Para funciones de cámara prepara también FFmpeg y libturbojpeg.
2. En un directorio vacío copia únicamente [configuration.yaml](configuration.yaml). Arranca el ejecutable hass con la opción -c seguida del directorio. Confirma los ajustes HTTP en el primer arranque y comprueba que escucha solo en el bucle local, puerto 18923. Comprueba el puerto tras reiniciar.
3. Crea una cuenta temporal y comprueba en Herramientas de desarrollador → Estados que aparecen las entidades Demo. Evita configurar dispositivos reales. Para conectar Hogar desde otro equipo usa un punto de acceso HTTPS con certificado válido. En esta prueba se utilizó un túnel ADB al equipo local y una CA temporal exclusiva de la compilación de laboratorio.
4. Si necesitas renovar la muestra, pasa exclusivamente la respuesta JSON de /api/states del servidor Demo por la entrada estándar de inventario.py. El script conserva solo los campos de presentación. No ejecutes la exportación contra una casa real.
5. Ejecuta las pruebas desde runtime con `./gradlew :app:testDebugUnitTest`. Las pruebas de ApplianceTest leen el inventario desde el repositorio. Al terminar apaga el emulador y la instancia temporal. Elimina las credenciales de prueba.

## Criterios de revisión

- Las fichas reutilizan NordicPanel, HomeVisual y la animación de retorno. La cuadrícula mantiene el tamaño de las tarjetas. El detalle se adapta a sus controles.
- Comprueba que CO y CO₂ se distinguen aun cuando las dos lecturas coinciden. Diferencia movimiento, humedad, alarma y presencia.
- Cambia una velocidad admitida y comprueba el estado en Home Assistant. Sin regulación, comprueba que no se muestra el selector.
- Revisa que la cortina parcialmente abierta ofrezca ambas direcciones. Una puerta de garaje, una verja y una válvula carecen de controles genéricos de apertura por seguridad.
- Verifica reproducción, pausa, volumen, consigna y humedad cuando existan las capacidades necesarias. Una entidad no disponible no ofrece acciones.
- El inventario incluye entidades internas y auxiliares, eventos y servicios. El cliente no crea una tarjeta por cada entrada de la API. Las pruebas no certifican la compatibilidad con dispositivos físicos ni con todas las integraciones.

## Resultados

La prueba móvil usó Android API 37. En Home Assistant se verificaron encendido, apagado y velocidades de 67 % y 100 %, cortina al 70 % y después al 40 %, audio en pausa y en reproducción, volumen al 39 % y objetivo de humedad al 44 %. Se comprobó el estado seco del sensor de agua. Las cámaras no forman parte del resultado, ya que el entorno no tenía FFmpeg ni libturbojpeg.

| Inicio | Ventilador | Cortina |
| --- | --- | --- |
| ![Panel](inicio.png) | ![Velocidad](ventilador.png) | ![Apertura](cortina.png) |

| Audio | Deshumidificador | Sensor |
| --- | --- | --- |
| ![Volumen](audio.png) | ![Humedad objetivo](humedad.png) | ![Fuga de agua](agua.png) |

| Regulación | Solo encendido y apagado | Temperatura |
| --- | --- | --- |
| ![Ventilador regulable](ventilador.png) | ![Sin control de porcentaje](fijo.png) | ![Consigna](termostato.png) |

Se comprobó la diferencia entre fan.ceiling_fan y fan.preset_only_limited_fan con ambos encendidos. El segundo no anuncia control porcentual. La bomba de calor Demo confirmó una consigna de 19 °C.

## Entrega a revisión

La guía visual, las fichas y la checklist están en docs/design y docs/release-checklist.md. Los elementos compartidos afectados son HomeVisual (pista y tirador), NordicPanel (icono y estado), CardReturn (cierre) y HomeAssistant (estado y validación de servicios). Appliance, ApplianceCard y ApplianceRange contienen los controles generales. Las fichas específicas de seguridad conservan su circuito de confirmación.

Queda por verificar el foco de estas fichas en un televisor real y el comportamiento en tablet y con letra ampliada. Los servicios de Demo no reproducen la latencia o los límites de cada fabricante. Los botones de acceso, la gestión de alarmas, el riego y el cortacésped no se accionan desde las fichas generales.
