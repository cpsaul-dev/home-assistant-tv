# Ficha de Tomasa

Referencia vigente: la propuesta de filas compactas con cabecera sans-serif de diciembre de 2026. El robot se identifica por su nombre y su estado. Su imagen no forma parte de la ficha.

| Sección | Criterio |
| --- | --- |
| Cabecera | Nombre centrado y estado en el contenido desplazable. Mostrar el secado y el lavado cuando la estación los indica. Batería, agua, detergente, filtro y depósito se muestran con icono y valor en la misma banda. Las etiquetas completas se conservan para lectores de pantalla. |
| Inicio móvil | Estado y consumibles arriba, mapa actual si Home Assistant publica la cámara del robot, acceso a Opciones de limpieza, zona y acciones. El mapa es pulsable. Si no hay vista previa, aparece el botón Mapa. Conserva Programar, A la base y Localizar robot. |
| Zona | Control de ancho completo con Todo, Habitaciones y Zonas, con la altura y el radio de las pastillas de categorías de Inicio. Las pastillas de habitación y zona son secundarias y compactas. Mantener los destinos reales de cada selección. |
| Opciones de limpieza | En móvil, hoja inferior modal de Material 3 con tirador, título y contenido desplazable para modo, pasadas, potencia y humedad. Al cerrarla se conserva la selección. En tablet y TV los controles siguen juntos en la ficha. |
| Modo | Una sola fila, con hasta cuatro botones de igual ancho e icono encima. La etiqueta puede usar varias líneas previstas. Mantener una sola selección y una altura que se adapte al texto de la fila. |
| Pasadas | Título e icono a la izquierda y selector 1×, 2×, 3× a la derecha, más fino que Zona. |
| Potencia | Sección independiente debajo de Pasadas, con etiquetas alineadas con los niveles del modelo. Ocultar cuando el modo no aspira. |
| Agua | Deslizador cuando el modo friega y Home Assistant publica un ajuste de humedad o agua. Alinear los extremos con Potencia. Para un rango numérico amplio, mostrar el nivel en el tirador y las tres referencias de humedad debajo. Usar los pasos de la entidad y evitar envíos duplicados. |
| Acciones | Iniciar limpieza, Pausar o Reanudar limpieza según la tarea actual, a todo el ancho. Segunda fila Programar y, si falta la vista previa, Mapa. Tercera fila A la base y Localizar robot. En la ficha de tablet y TV, Volver queda en el pie fijo. En móvil se usa Atrás del sistema. |

Programar abre el editor semanal existente. Mapa abre el mapa actual y el historial de Dreame. Debajo del mapa actual, Zonas prohibidas abre un editor: + Zona coloca un rectángulo de 80 × 50 cm que se arrastra, se redimensiona por las esquinas y se gira con ○; en TV, OK alterna mover, tamaño y girar, y las flechas aplican el cambio. Al elegir una zona el mapa se acerca a ella. Conserva soporte para los modelos con capacidades distintas. Antes de cerrar un cambio, compara una captura en claro con esta guía y ejecuta los casos correspondientes de la [checklist](../release-checklist.md).

Para localizar una función, consulta el [mapa de código y llamadas](robot-code.md).
