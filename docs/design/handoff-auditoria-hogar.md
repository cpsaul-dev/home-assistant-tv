# Handoff de revisión visual de Hogar

La auditoría se hizo sobre Hogar 0.3.46. El alcance es el cliente para móvil, tablet y TV, incluidas las superficies que presenta el acceso rápido. El contrato de esta revisión es la [guía de fichas de Hogar](fichas-hogar.md), la [referencia de Tomasa](robot.md) y la [checklist de publicación](../release-checklist.md).

## Hallazgos y cambios

| Hallazgo de auditoría | Cambio aplicado en orden |
| --- | --- |
| Tomasa, el hervidor y sus herramientas usaban combinaciones de crema y azul distintas. El hervidor y las herramientas del robot conservaban una paleta fija al abrirse en modo oscuro. | Primero, `HomeVisual` reunió los roles de superficie, texto, acción, borde, éxito y error. El tema claro conserva el crema y azul marino. Las fichas y herramientas aplican los roles de Material en oscuro. |
| Los bordes de foco, pulsación, selección y deshabilitado tenían implementaciones independientes. | La base comparte formas y estados de control. El foco dibuja un contorno de dos dp, la selección aplica un relleno y los controles deshabilitados mantienen contraste y pierden el relleno de acción. Los radios, tamaño táctil, título y separación se reutilizan donde tienen el mismo papel. |
| Las fichas repetían una superficie alrededor de cada sección y volvían a enmarcar los controles internos. | Zona, modo, pasadas, potencia y temperatura se agrupan con títulos y espaciado. La barra de indicadores, los selectores y las tarjetas con contenido propio mantienen su superficie. |
| En pantallas estrechas los modos del hervidor dependían de encoger el texto e impedían que la etiqueta saltara de línea. | Los dos modos conservan una fila de ancho repartido, un mínimo táctil de 48 dp y hasta dos líneas. Los controles del hervidor conservan su contraste de foco y su iconografía. |
| El menú y la acción de las automatizaciones se veían como dos botones del mismo nivel dentro de otra tarjeta. | Ejecutar usa el rol primario y el menú el tratamiento sin relleno. Con letra ampliada y ancho de móvil, el listado utiliza una columna. |
| Diagnóstico, licencias, registro Matter, detalle de integración y detección de red abrían ventanas clásicas de Android. | Se reutilizaron los paneles de Hogar, con desplazamiento para texto largo y las acciones existentes. |
| El escáner y varias casillas de ajustes repetían colores locales para superficies y controles comunes. | El visor y sus controles usan los tokens compartidos. Las casillas de verificación usan tinta, azul marino y texto secundario comunes. |

## Inventario

Los nombres Java de la tabla son relativos a `runtime/app/src/main/java/org/homeruntime/tv/`.

| Archivos auditados | Resultado |
| --- | --- |
| `HomeVisual.java`, `NordicPanel.java` | Añadido y modificado, respectivamente. Roles visuales, tipografía de presentación, radios, espacio, estados interactivos y automatizaciones. |
| `RobotPanel.java`, `RobotToolsPanel.java`, `KettleSheet.java` | Modificados. Temas, jerarquía, secciones y acciones usan la base común. Los datos y las llamadas a Home Assistant mantienen sus rutas. |
| `HomeActivity.java`, `MatterQrActivity.java` | Modificados. Diálogos de diagnóstico, licencias, red e integraciones en el estilo de Hogar. Colores comunes para casillas, visor y controles del escáner. |
| `AutomationEditor.java`, `AutomationTriggerEditor.java`, `DevicePairing.java`, `IntegrationSetup.java`, `SetupGuide.java`, `PowerCard.java`, `NfcActions.java`, `KettlePanel.java`, `QuickHomeActivity.java` | Sin edición directa. Montan sus controles o superficies con `NordicPanel` o las fichas compartidas. El acceso rápido con fondo oscuro conserva sus roles de superposición. |
| `LocalLoginActivity.java` | Sin edición directa. Conserva la web de autenticación de Home Assistant y la gestión de errores de su flujo. |
| `WeatherBadge.java`, `WinterBackdrop.java`, `robot/ui/RobotMapView.java` | Revisados y sin cambios. Dibujan tiempo, paisaje y mapa. El hallazgo era el tratamiento de los controles y de la superficie contigua, no esos contenidos. |
| `runtime/app/src/main/res/values/home_dimensions.xml` y recursos de texto e iconos | Sin cambios. La separación del tiempo es específica del encabezado. Los nuevos tokens se comparten entre los componentes programáticos. Los iconos y textos existentes cubren las acciones. |
| `docs/release-checklist.md`, `docs/design/README.md`, este handoff | Modificados para registrar los nuevos casos, dónde está la base y cómo repetir la revisión. |

El inventario excluye la app de Casa Server, el launcher como producto separado y las clases de datos, red y persistencia de Hogar.

## Verificación y decisiones para revisión

La compilación debug, Android Lint y las 18 pruebas unitarias pasaron. Esta entrega queda en la rama local `ui/hogar-auditoria-visual` para revisión.

En el emulador, con Home Assistant simulado, pasaron Tomasa y Mi Kettle en móvil claro y tablet oscuro. Se verificaron los modos en una fila, el orden de las acciones, la selección y el regreso desde Programar, Mapa y Consumibles. Diagnóstico abrió sus acciones de exportar, compartir y cerrar. La tarjeta de una automatización simulada mostró la acción Ejecutar con texto al 140 %. Las pruebas usaron exclusivamente accesorios simulados.

- Comparar contraste y jerarquía de controles claros y oscuros, incluidos seleccionado con foco, no seleccionado y deshabilitado. Revisar también con letra al 130–150 %.
- En Google TV, recorrer Inicio, automatizaciones y ambas fichas con mando. Comprobar contorno de foco visible, salida con Atrás, superficie al hacer scroll y ausencia de saltos al recibir una lectura.
- En un móvil con cámara real, comprobar la legibilidad del escáner sobre fondos muy claros y muy oscuros, acceso a linterna y retorno al formulario Matter.
- Programar conserva el selector de hora nativo de Android. Revisar el flujo con mando y decidir si se prefiere un selector propio de Hogar.
- La extensión del tema dinámico a toda la pantalla de Inicio queda para revisión de diseño. Inicio conserva sus colores sobre el paisaje y el acceso rápido conserva su integración con el launcher. Esta tanda unifica los controles compartidos y aplica tema claro y oscuro en fichas, herramientas y tiles de automatización.

## Revisión de Hogar 0.3.47

La revisión del Streamer añadió al inventario `DashboardEntities.java`, `HomeAssistant.java`, `HomeActivity.java`, `NordicPanel.java`, sus pruebas y las cadenas de «No disponibles». También ajustó el visor de `MatterQrActivity.java` para que su marco conserve contraste y quede separado de los controles.

La cuadrícula de Inicio reserva el mismo alto para dos líneas de nombre y una de estado. Los títulos de Sensores y Dispositivos usan la misma distancia hasta el contenido. Las pastillas de sensores conservan el fondo oscuro con foco de mando. Inicio muestra el nombre del dispositivo cuando Home Assistant añade un sufijo genérico al control principal, conserva los nombres personalizados y excluye indicadores LED y entidades auxiliares.

Las tarjetas sin conexión se agrupan en «No disponibles». La sección se oculta cuando está vacía. El estado de favorito se conserva y la tarjeta vuelve al grupo de activos al recuperarse.

La prueba óptica del lector Matter se omitió por indicación del usuario.

El Streamer confirmó 16 px entre cada título y su primera fila. El fondo de la pastilla enfocada y sin foco midió el mismo color, con contorno blanco al enfocar. La cortinilla desplazó seis tarjetas completas sin cambiar sus dimensiones y se cerró con Derecha. Pasaron Lint y 20 pruebas unitarias.

En móvil emulado, con datos ficticios, se comprobaron cuatro pastillas de sensores enteras en el primer ancho y nuevas pastillas completas después de deslizar. Las categorías conservaron una fila y mostraron controles nuevos completos al desplazarse. La prueba también confirmó que «Dormitorio uno» aparece en «No disponibles» y que el LED auxiliar queda fuera de Inicio. El hervidor y Tomasa se abrieron con el mando del Streamer y Atrás devolvió el foco a su tarjeta.

La revisión también añadió `AutomationEditor.java` al inventario. Al cargar la lista en TV, el botón de crear recibe el foco inicial del mando.

## Revisión integral posterior

La [auditoría de Hogar 0.3.49](auditoria-hogar-0349.md) registra el inventario actualizado, los problemas de color y tamaño de las fichas, y la restauración del desplazamiento libre de las pastillas.
