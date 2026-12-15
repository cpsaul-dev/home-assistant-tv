# Auditoría integral de la interfaz de Hogar 0.3.49

La revisión cubre la app Hogar en móvil, tablet y Android TV y las vistas de Hogar que abre el acceso rápido. Parte de las capturas del usuario y corrige el alcance del [handoff anterior](handoff-auditoria-hogar.md). Casa Server y el launcher como aplicaciones separadas quedan fuera de este informe.

## Hallazgos y cambios

| Superficie | Hallazgo | Corrección o decisión |
| --- | --- | --- |
| Sistema visual | El hervidor seguía tomando el tema oscuro del sistema. Con ello, dos fichas abiertas en la misma app podían tener superficies opuestas. | Se reutiliza una sola paleta crema para las fichas de Hogar. El acceso rápido conserva su superficie propia. |
| Inicio y Habitaciones | El recorte ocultaba pastillas al detenerse. La corrección previa también reajustaba la posición del desplazamiento y el gesto podía ceder a la cortinilla cuando llegaba a un extremo. | Se recupera el gesto nativo en una fila. Las pastillas entran y salen por el borde de pantalla, con transición suave y sin recorte adicional ni reajuste al detenerse. Las filas con contenido desplazable conservan el gesto en ambas direcciones. |
| Tomasa | La cabecera conservaba una flecha y un menú de una referencia anterior. La barra de lecturas podía cortar Depósito. Los modos tenían un alto mínimo de 80 dp y la acción principal tenía otro distinto. | Se deja el título en el contenido, se pone Volver en el pie fijo y Consumibles al final de las acciones. Los indicadores usan icono y valor, con la etiqueta completa accesible. Los modos tienen igual ancho y altura por fila sin el mínimo de 80 dp. Los botones de acción parten de una altura táctil común. |
| Mi Kettle y herramientas | Las dos opciones debían conservar el mismo tamaño bajo ambos temas. En el hervidor de TV y el acceso rápido, una etiqueta larga podía aumentar solo uno de los dos controles de la fila. | La ficha táctil usa el crema compartido y mantiene ambos modos en una fila. La ficha compacta usa el mismo alto por fila. |
| Automatizaciones e Integraciones | Títulos de longitud distinta podían producir tiles de diferente altura dentro de una fila. Integraciones conservaba varias columnas en móvil con letra grande. El mensaje de búsqueda vacía podía heredar el color del sistema. | Las dos pantallas comparten filas de altura igualada. Integraciones usa una columna con letra grande en móvil y el mensaje vacío usa color de texto explícito. |
| Enchufe, bombillas y cerraduras | Los controles estándar y los diálogos ya heredan la superficie y el foco de Hogar. | Se revisa el contraste y la navegación del panel. Los controles de dispositivo y sus confirmaciones conservan su comportamiento. |

## Inventario de superficies

Los nombres Java son relativos a `runtime/app/src/main/java/org/homeruntime/tv/`.

| Grupo | Archivos revisados | Alcance de la comprobación |
| --- | --- | --- |
| Base visual y navegación | `HomeVisual.java`, `NordicPanel.java`, `HomeActivity.java`, `WinterBackdrop.java`, `WeatherBadge.java` | Cambios en paleta, filas y gestos. Se revisan Inicio, categorías, sensores, títulos, Habitaciones, foco y retorno. Paisaje y tiempo conservan su presentación propia. |
| Fichas y accesorios | `RobotPanel.java`, `RobotToolsPanel.java`, `KettleSheet.java`, `KettlePanel.java`, `PowerCard.java`, `robot/ui/RobotMapView.java` | Se modifican Tomasa y Mi Kettle. Se revisan las entradas de Enchufe y herramientas. Los recursos de cámara, mapa e historial mantienen sus rutas. |
| Automatizaciones y NFC | `AutomationEditor.java`, `AutomationTriggerEditor.java`, `NfcActions.java` | Heredan las superficies y filas compartidas. Se revisan el listado, el menú y la confirmación. La prueba de una etiqueta física queda pendiente. |
| Integraciones y emparejamiento | `IntegrationSetup.java`, `DevicePairing.java`, `MatterQrActivity.java` | Se corrige el estado vacío y la cuadrícula. Se revisan el selector de protocolos y el formulario manual de Matter. Seguimos dejando fuera una lectura con cámara real por indicación del usuario. |
| Configuración inicial y acceso rápido | `SetupGuide.java`, `LocalLoginActivity.java`, `QuickHomeActivity.java`, rutas de Ajustes y guía en `HomeActivity.java` | Se distingue el contenido de Hogar de las pantallas del launcher y de inicio de sesión web. Cambiar de servidor real y repetir el alta con una cuenta externa quedan fuera de esta prueba. |
| Recursos visuales | `home_dimensions.xml`, cadenas de Tomasa y recursos de foco e iconos | Se acorta la etiqueta visible del cuarto modo. Se retiran el icono Atrás y el texto de menú que dejaron de usarse en la ficha. |

## Registro de pruebas

Las comprobaciones de dispositivo usan datos ficticios cuando se pueden reproducir en un emulador. En el Streamer, la comprobación de foco no ejecuta órdenes a cerraduras, robots, luces o enchufes. La [checklist de publicación](../release-checklist.md) identifica las pruebas físicas y los recorridos pendientes.

- Gradle compiló depuración y producción. Lint y las 20 pruebas unitarias de la tarea `calidad` pasaron. Se verificó la firma de la APK y el certificado coincide con el de 0.3.48.
- En el móvil emulado, las filas de sensores y categorías desplazaron su contenido en ambos sentidos. El gesto en las filas conservó el foco de interacción y la cortinilla abrió desde fuera de las filas y cerró con Atrás. La primera y última pastilla se vieron completas al llegar a los extremos y la posición se mantuvo al soltar. Se comprobó la separación entre el título de la sección y su contenido.
- En modo oscuro, Tomasa mostró los cuatro indicadores en una línea, el modo real preseleccionado y los botones de modo del mismo ancho y alto. Consumibles abrió desde el final de la ficha y Volver permaneció visible durante el desplazamiento. Mi Kettle conservó el crema y las dos opciones del selector alineadas.
- En el Streamer, los encabezados de Sensores y Dispositivos conservaron un margen de 16 px respecto a su contenido. El foco añadió un contorno blanco a la pastilla sin cambiar su fondo oscuro. Izquierda desplazó el conjunto con Habitaciones y derecha devolvió el foco a Inicio. Se midieron seis tarjetas con el mismo ancho y alto antes y después del desplazamiento.
- En móvil se abrieron Automatizaciones y su confirmación, Integraciones con dos entradas ficticias y el formulario manual de Matter desde el selector de protocolos.
- En tablet emulada con letra al 125 %, Tomasa conservó los indicadores y cuatro modos alineados. Ambas fichas conservaron la superficie crema y Volver.
- El mando del Streamer abrió las fichas del hervidor y del robot. Atrás restauró el foco de sus tarjetas. También alcanzó Ajustes y Automatizaciones. La lista separó tres dispositivos no disponibles y conservó los nombres sin el sufijo de entidad ni las tarjetas auxiliares.
- Queda pendiente comprobar NFC físico, la cámara de Matter por indicación del usuario, un mapa real de Dreame y los flujos que requieren una cuenta externa. No se enviaron órdenes a los dispositivos.
