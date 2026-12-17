# Ajustes de Hogar 0.3.79

El menú de tres puntos mantiene Ajustes, la edición del orden en teléfono y Automatizaciones. Las tarjetas ocultas y las integraciones tienen un solo destino en Ajustes. Se conserva el acceso a la guía desde Ayuda. El menú usa los mismos botones, fondo y navegación de NordicPanel.

| Grupo | Destinos y criterio |
| --- | --- |
| Pantalla de inicio | Nombre sincronizado si hay conexión configurada, fondo local, categorías y recuperación de tarjetas ocultas. |
| Dispositivos e integraciones | Registro de dispositivos, integraciones y detección de Thread y Zigbee. Detectar hardware es distinto de buscar el servidor. |
| Avisos y permisos | En teléfono, entrada y salida de Casa, aviso de puerta vinculada al servidor actual, permiso de actividad si hay soporte y batería. En teléfono y tablet, ubicación al abrir la puerta y recordatorios de ventilación. En TV se omite el grupo. |
| Conexión y servidor | Conexión manual, búsqueda si el servidor es externo, Casa Server si está disponible en TV y panel web cuando el servidor local está preparado. |
| Ayuda y diagnóstico | Guía para el panel configurado, diagnóstico con exportación o envío explícito e información de versión. |

La ubicación al abrir la puerta y los eventos de zona tienen permisos y usos distintos. Se conservan las comprobaciones de huella, la calibración y las automatizaciones del servidor. Editar orden abre directamente el panel para arrastrar. La guía también necesita el panel. El resto de los submenús devuelve el foco a su origen al volver mediante la ruta de Ajustes.

## Evaluación

| Criterio | Resultado | Evidencia |
| --- | --- | --- |
| Inventario anterior y nuevo | Pasa | 20 identificadores de acción coincidentes y traducciones en español e inglés. |
| Compilación y controles automáticos | Pasa | 43 pruebas, Lint sin incidencias y APK firmada con el certificado anterior. |
| Instalación en Honor | Pasa | Versión 0.3.79, código 85. Servicio de pasos en primer plano con pantalla bloqueada. |
| Navegación táctil, foco de TV y letra ampliada | Bloqueado | Honor bloqueado, sin recorrido visual en tablet o TV. Se cotejaron las rutas y condiciones en código. |
| Indicador de pasos | Pendiente | Al volver a iniciar el servicio después de actualizar se observó importancia 2 en el canal de pasos y 4 en el de puerta. No se verificó un acercamiento físico. |
