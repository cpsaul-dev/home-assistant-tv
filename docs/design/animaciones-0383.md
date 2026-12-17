# Revisión de movimiento de Hogar 0.3.83

Referencia de diseño en [Fichas de Hogar](fichas-hogar.md). Se mantiene el orden de las acciones, el tema de Hogar y el contrato con Home Assistant. No se modifican automatizaciones, servicios ni autorizaciones.

## Inventario y cambio

- NordicPanel, WinterBackdrop y MobileDevicePage. Aplicar márgenes antes de medir cuando ya están disponibles, respetar el contorno de los diálogos y pintar la superficie de las páginas desde la apertura. Detener la cortina al desmontarla. Cancelar el ajuste de categorías si se cancela el gesto. Evitar difuminados sobre controles y detener el fondo cuando la ventana pierde visibilidad.
- HomeActivity. Retirar el indicador de refresco al pausar o descartar la respuesta de otra red. Se conserva la última cuadrícula.
- KettleSheet y KettlePanel. Desplazamiento sin degradado y una única reanudación del sondeo al cerrar el editor si sigue abierta la ficha.
- RobotPanel. Reservar la altura del mapa desde que se conoce la cámara. El icono abre el mapa durante la carga. Si cambia la planta, descartar la respuesta anterior y atender la petición nueva. Preparar la hoja de opciones antes de mostrarla y evitar pedir foco al cerrarla con el dedo.
- Sin cambios locales en los editores de automatizaciones y condiciones, integración y emparejamiento, guía, ajustes, PowerCard, RingPanel, herramientas y visor del mapa. Comparten la presentación o conservan controles propios sin cambios. Acceso local, cámara QR, NFC, proximidad, widget y QuickHomeActivity quedan pendientes de prueba física o de un entorno específico.
- Versión de distribución en runtime/app/build.gradle.kts. Código 89.

## Evaluación

Emulador Android API 37, 1080 × 2400, 420 dpi y 240 dpi para ancho de tablet. Interfaz inglesa con servidor simulado y datos ficticios. El alta inicial y la guía se recorrieron antes de actualizar. Las comprobaciones posteriores corresponden a debug. La firma de distribución se cotejó con 0.3.82.

| Criterio | Resultado observado |
| --- | --- |
| Inicio y Habitaciones | Apertura y cierre con movimiento normal y escala de animadores cero. El título y la rejilla vuelven a su posición. |
| Refresco y reanudación | Capturas idénticas tras refrescar y volver del segundo plano con movimiento reducido. Cuatro dispositivos visibles. |
| Accesorios | Luz con barra al 59 %, hervidor con cuatro botones, cerradura con tres acciones. Sin órdenes de apertura. |
| Robot | Mapa, hoja expandida, programación y retorno accesibles. Se vio la ficha compacta a 240 dpi. |
| Ajustes y automatizaciones | Se abrieron los cinco grupos con modo nocturno del sistema y la lista y editor de automatizaciones. |
| Altas | Se abrió el selector y el estado de error de Matter. El servidor de prueba no ofrece emparejamiento. |
| Compilación | Debug y release, lint y 49 pruebas unitarias superadas. Sin entradas de caída de Hogar durante el recorrido final. |

Las capturas verifican estados visibles. No miden todos los fotogramas. Queda comprobar la fluidez en equipos físicos, cambios de red y planta durante la carga, texto ampliado, varias filas de sensores, historial con datos, cámara y foco del mando. No se certifica rendimiento con el renderizado del emulador.
