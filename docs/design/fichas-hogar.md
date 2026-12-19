# Fichas de Hogar

- Parte de la referencia aprobada para la ficha concreta. Enumera las acciones visibles y revisa ese inventario antes de añadir otro botón.
- En Tomasa, Mi Kettle, Automatizaciones y Enchufe usa crema y azul marino dentro de Hogar en ambos modos del sistema. Automatizaciones conserva el paisaje de Hogar detrás de sus tarjetas y el enchufe del acceso rápido usa la paleta del launcher. Distingue selección, foco y deshabilitado también en escala de grises.
- Usa superficies tonales suaves y bordes discretos. Mantén juntos los controles relacionados y evita repetir etiquetas o encerrar cada elemento en otra tarjeta.
- En teléfono, Tomasa, Mi Kettle y Ring con vídeo abren una pantalla crema a tamaño completo. Ring usa la misma presentación en tablet. Respeta las barras del sistema y desplaza verticalmente el contenido. En el móvil, Atrás del sistema cierra la ficha o regresa a su pantalla principal. Tomasa y Mi Kettle conservan la presentación de ficha en tablet. Android TV conserva la presentación de ficha.
- Da prioridad visual a la acción principal. Mantén las acciones secundarias de una misma fila con igual anchura, altura y radio.
- Usa márgenes de 8–12 dp entre secciones, iconos de 20–24 dp en acciones y áreas táctiles de al menos 48 dp. Ajusta las etiquetas antes de comprimir botones. Conserva el nombre completo en la descripción accesible si introduces un texto abreviado.
- Comprueba que Atrás sigue accesible al desplazar. Verifica una pantalla estrecha, una tablet, tema claro y oscuro, y letra ampliada. Usa capturas con datos de prueba.
- Muestra la lectura disponible del servidor y una ausencia explícita para los sensores no expuestos. Los controles dependen de la capacidad, el estado y la confirmación del dispositivo.

Ring agrupa las entidades de una misma entrada del registro de Home Assistant. La ficha muestra batería, último timbre y movimiento solo cuando llegan esos datos. Ver en directo abre el visor existente cuando Home Assistant expone una cámara en directo. En el modelo de solo audio, se conserva la ficha compacta. En teléfono, la ficha ofrece Abrir puerta y Escuchar. Escuchar empieza con el micrófono silenciado. Al contestar se muestran micrófono, salida de sonido, apertura con huella y Colgar. Los sensores binarios con clase humo usan icono propio y distinguen «Sin humo», «Humo detectado» y «No disponible».

En las luces sin RGB, la ficha da prioridad al encendido y muestra el brillo directamente si la entidad lo admite. El icono de estado va junto a su texto. La pista y el tirador aparecen desde el primer fotograma de la ficha. El ajuste se envía al soltar. Las luces con capacidad de temperatura pueden ajustarla desde la misma ficha.

En Mi Kettle, los preajustes de temperatura son botones con icono, grados y uso. Resalta la selección y deshabilita las temperaturas que la entidad no admite. Con poco ancho o letra ampliada, usa dos filas. El control de duración conserva su deslizador.

En teléfono, Ajustes → Integraciones → Ring agrupa Ajustar audio y Acción rápida. La medición solo se inicia al pulsar Calibrar interferencia. Durante la escucha se puede detener, comparar el original y el filtrado, elegir la intensidad y guardar o restablecer. Se reutilizan el panel crema y los controles seleccionables de Hogar. La calibración no ofrece acciones de apertura del portal.

En Ajustar audio, «Grabar muestra (5 s)» es una acción secundaria independiente de calibrar. Tras la cuenta atrás se sustituye por escuchar, guardar WAV y eliminar. Se conserva la calibración y se usa el selector de documentos del sistema para decidir el destino.

En las llamadas de interfono, Hablar o Silenciar, Altavoz y Colgar comparten fila. Abrir puerta queda separado. Mejorar voz se configura en Ajustes. La ayuda permanece fuera de la llamada activa. Ajustar audio prioriza la calibración y agrupa la grabación bajo Diagnóstico de audio.

En móvil con Android 11 o posterior, la cerradura y el interfono de audio comparten gestos. Mantener pulsado abre la ficha. Un toque muestra inmediatamente el deslizador de la acción rápida. Tanto en Casa como fuera, se debe completar el gesto y pasar la biometría. Tocar otra vez no confirma. Si se elige Detalles se abre la ficha. Contestar nunca autoriza la puerta.

El deslizador sigue al dedo sin saltos. Al alcanzar el 85 % del recorrido se admite un pequeño retroceso hasta el 80 % al soltar. Si se retrocede más, hay que volver a alcanzar el 85 %. Un toque aislado, una cancelación o un gesto corto no piden biometría. La acción se identifica antes de confirmar. Si el dispositivo no admite liberar el pestillo, las acciones de apertura rápida se presentan como Desbloquear. Si pierde esa capacidad tras la confirmación, no se sustituye la orden ni se reintenta.

## Regreso a la tarjeta de Inicio

CardReturn y la ficha del interfono utilizan CardMotion. Un único animador mueve la superficie redondeada y coordina la aparición de los controles al abrir (320 ms) y cerrar (260 ms). El fondo de Inicio conserva su luminosidad. El radio de las páginas completas llega a cero al alcanzar los bordes de la pantalla. Los controles conservan su tamaño. Se retiran antes de contraer la superficie. La tarjeta de origen se vuelve a localizar por entidad al cerrar. Sin origen visible completo o con las animaciones desactivadas, el cambio es inmediato. Las llamadas entrantes conservan su propio flujo.

## Entidades generales y controles graduables

Se usa el dominio y la clase de dispositivo publicados por Home Assistant. La tarjeta conserva su lugar en la cuadrícula. Dentro de la ficha el pictograma precede al estado y solo se presenta el selector si existen capacidades, una lectura numérica y un rango válido. Ventilación usa los niveles anunciados y separa apagar de regular. Cortinas y persianas utilizan el porcentaje abierto y las acciones disponibles. Los reproductores convierten el volumen normalizado a porcentaje. Climatización y agua muestran consigna y temperatura actual cuando se conocen. Los sensores no accionables muestran su estado.

El control de persianas se limita a toldos, persianas, estores y cortinas identificados por su clase. No se asigna a un acceso, una válvula, una alarma ni a un mecanismo sin identificar. Los avisos de CO y CO₂ conservan el símbolo químico.

La guía de alta comienza preguntando si ya existe un servidor. La consulta del proyecto y la descarga de la aplicación independiente son acciones distintas. Desde Acerca de se accede a privacidad.

Con Habitaciones desplegado, el borde interior de la fila de categorías debe mostrar pastillas completas. Se conserva el desplazamiento horizontal y la selección al cerrar el panel.

## Automatizaciones

Agrupar en cuadrícula adaptable con el nombre y el estado arriba, y el interruptor y el menú alineados abajo. Las celdas vacías no determinan la altura de una fila. Mostrar búsqueda cuando la lista desborde la pantalla o se conserve una consulta. En el formulario, Guardar es la acción principal. Añadir usa una pastilla de 40 dp con área táctil de 48 dp. El acceso al editor avanzado es textual. Los pasos complejos se numeran y conservan sus nombres cuando los tienen.
