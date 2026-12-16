# Fichas de Hogar

- Parte de la referencia aprobada para la ficha concreta. Enumera las acciones visibles y revisa ese inventario antes de añadir otro botón.
- En Tomasa, Mi Kettle, Automatizaciones y Enchufe usa crema y azul marino dentro de Hogar en ambos modos del sistema. Automatizaciones conserva el paisaje de Hogar detrás de sus tarjetas y el enchufe del acceso rápido usa la paleta del launcher. Distingue selección, foco y deshabilitado también en escala de grises.
- Usa superficies tonales suaves y bordes discretos. Mantén juntos los controles relacionados y evita repetir etiquetas o encerrar cada elemento en otra tarjeta.
- En teléfono, Tomasa, Mi Kettle y Ring abren una pantalla crema a tamaño completo. Ring usa la misma presentación en tablet. Respeta las barras del sistema y desplaza verticalmente el contenido. En el móvil, Atrás del sistema cierra la ficha o regresa a su pantalla principal. Tomasa y Mi Kettle conservan la presentación de ficha en tablet. Android TV conserva la presentación de ficha.
- Da prioridad visual a la acción principal. Mantén las acciones secundarias de una misma fila con igual anchura, altura y radio.
- Usa márgenes de 8–12 dp entre secciones, iconos de 20–24 dp en acciones y áreas táctiles de al menos 48 dp. Ajusta las etiquetas antes de comprimir botones. Conserva el nombre completo en la descripción accesible si introduces un texto abreviado.
- Comprueba que Atrás sigue accesible al desplazar. Verifica una pantalla estrecha, una tablet, tema claro y oscuro, y letra ampliada. Usa capturas con datos de prueba.
- Muestra la lectura disponible del servidor y una ausencia explícita para los sensores no expuestos. Los controles dependen de la capacidad, el estado y la confirmación del dispositivo.

Ring agrupa las entidades de una misma entrada del registro de Home Assistant. La ficha muestra batería, último timbre y movimiento solo cuando llegan esos datos. Ver en directo abre el visor existente cuando Home Assistant expone una cámara en directo. En el modelo de solo audio, Abrir Ring aparece si la app oficial está instalada. La conversación se atiende en Ring. Los sensores binarios con clase humo usan icono propio y distinguen «Sin humo», «Humo detectado» y «No disponible».

En las luces sin RGB, la ficha da prioridad al encendido y muestra el brillo directamente si la entidad lo admite. El icono de estado va junto a su texto. La pista y el tirador aparecen desde el primer fotograma de la ficha. El ajuste se envía al soltar. Las luces con capacidad de temperatura pueden ajustarla desde la misma ficha.

En Mi Kettle, con los preajustes de temperatura en una fila, centra el tirador bajo el preajuste seleccionado. La pista conserva los mismos márgenes que el control de duración. Con las opciones en varias filas, conserva el recorrido lineal y el preajuste resaltado.
