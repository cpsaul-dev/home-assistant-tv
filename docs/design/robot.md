# Ficha de Tomasa

Referencia vigente: la propuesta de filas compactas con cabecera sans-serif de diciembre de 2026. El robot se identifica por su nombre y su estado. Su imagen no forma parte de la ficha.

| Sección | Criterio |
| --- | --- |
| Cabecera | Nombre centrado y estado en el contenido desplazable. Batería, agua, detergente, filtro y depósito se muestran con icono y valor en la misma banda. Las etiquetas completas se conservan para lectores de pantalla. |
| Zona | Control de ancho completo con Todo, Habitaciones y Zonas, con la altura y el radio de las pastillas de categorías de Inicio. Mantener los destinos reales de cada selección. |
| Modo | Una sola fila, con hasta cuatro botones de igual ancho e icono encima. La etiqueta puede usar varias líneas previstas. Mantener una sola selección y una altura que se adapte al texto de la fila. |
| Pasadas | Título e icono a la izquierda y selector compacto 1×, 2×, 3× a la derecha, con la misma altura visual que Zona. |
| Potencia | Sección independiente debajo de Pasadas, con etiquetas alineadas con los niveles del modelo. Ocultar cuando el modo no aspira. |
| Agua | Deslizador cuando el modo friega y Home Assistant publica el ajuste global de volumen, humedad o nivel. Alinear los extremos de la pista con Potencia y mostrar el mínimo, el máximo y el valor confirmado. Tomar los pasos de la entidad del robot y evitar envíos duplicados. |
| Acciones | Iniciar limpieza a todo el ancho. Segunda fila Programar y Mapa. Tercera fila A la base y Localizar robot. Volver queda en el pie fijo. |

Programar abre el editor semanal existente. Mapa abre el mapa actual y el historial de Dreame. Conserva soporte para los modelos con capacidades distintas. Antes de cerrar un cambio, compara una captura en claro con esta guía y ejecuta los casos correspondientes de la [checklist](../release-checklist.md).

Para localizar una función, consulta el [mapa de código y llamadas](robot-code.md).
