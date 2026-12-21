# Código del robot · funciones y llamadas

La [guía de la ficha](robot.md) describe la interfaz. Este documento indica dónde seguir cada acción en el código.

## Entrada, datos y estado

1. [HomeActivity.selectDevice](../../runtime/app/src/main/java/org/homeruntime/tv/HomeActivity.java) identifica la entidad `vacuum.*` y abre `RobotPanel` con el ejecutor `deviceControls` y la conexión activa.
2. [RobotPanel](../../runtime/app/src/main/java/org/homeruntime/tv/RobotPanel.java) empieza con `cachedRobotDetails` si hay datos del panel. `load(null)` actualiza en segundo plano. Los refrescos cortos usan `robotState`, que consulta `GET /api/states/{entity_id}`. Las lecturas completas usan `robotDetails`, que combina `GET /api/states` con el registro del dispositivo y sus entidades vinculadas.
3. [RobotVacuum.Details](../../runtime/app/src/main/java/org/homeruntime/tv/RobotVacuum.java) interpreta capacidades, estado, batería, depósitos, filtro, modos, mapa y destinos. Los registros de Home Assistant permiten distinguir los ajustes del robot de los ajustes específicos de cada habitación.
4. `render` pinta la observación disponible. `load(Action)` envía una sola orden a la vez. La respuesta vuelve al hilo principal, se comprueba que la ficha y su conexión sigan activas, y se actualizan los controles. Un primer fallo breve en el refresco conserva la lectura visible y dispara otro intento. Los modos, la potencia y el agua solicitan confirmación después de una escritura aceptada.

## Acciones y servicios

Los adaptadores HTTP están en [HomeAssistant](../../runtime/app/src/main/java/org/homeruntime/tv/HomeAssistant.java). Las órdenes se envían como `POST /api/services/{dominio}/{servicio}`.

| Control | Funciones | Servicio o lectura |
| --- | --- | --- |
| Todo, Habitaciones, Zonas y pasadas | `addScope`, `renderTargets`, selectores de pasadas | Guardan el borrador local. `startCleaning` envía los destinos y las pasadas. |
| Iniciar limpieza | `startCleaning` → `cleanRobot` | `vacuum.start` para Todo con una pasada. Dreame usa `vacuum_clean_segment` o `vacuum_clean_zone` con destinos y repeticiones. `cleanRobot` vuelve a verificar mapa y capacidades. |
| Pausar, A la base y Localizar | `startCleaning`, `action` → `controlRobot` | `vacuum.pause`, `vacuum.return_to_base`, `vacuum.locate`. Comprueba el estado antes de enviar. |
| Modo | `addMode` → `setRobotMode` | `select.select_option` con la opción exacta del selector de limpieza. |
| Potencia | `renderPower`, `commitPower` → `controlRobot` | `vacuum.set_fan_speed` con un valor de `fan_speed_list`. En Solo fregar se oculta la sección. |
| Cantidad de agua | `renderWater`, `commitWater` → `setRobotWater` | Lee el ajuste global `wetness_level`, `mop_pad_humidity` o `water_volume`. Envía `select.select_option` o `number.set_value` según la entidad. `waterStops` usa las opciones o el rango y paso que informa el servidor. |
| Programar | `RobotToolsPanel.openSchedule` → `robotScheduleConfig`, `saveAutomation` | `GET` y `POST /api/config/automation/config/{id}`. [RobotSchedule](../../runtime/app/src/main/java/org/homeruntime/tv/RobotSchedule.java) construye una automatización semanal de toda la casa. Se comprueba la revisión anterior y se vuelve a leer después de guardar. |
| Mapa e historial | `RobotToolsPanel.openMaps`, `MapSection.load` → `robotMap` | La cámara usa `GET /api/camera_proxy/{entity_id}`. Para una limpieza, se localiza el índice actual por marca de tiempo y se pide la imagen mediante `GET /api/camera_history_map_proxy/{entity_id}`. |
| Zonas prohibidas | `RobotToolsPanel.openZones`, `ZoneEditor`, [RobotZoneEditorView](../../runtime/app/src/main/java/org/homeruntime/tv/robot/ui/RobotZoneEditorView.java) → `robotZones`, `saveRobotZones` | Pide primero la imagen (Dreame calcula `calibration_points` al dibujarla) y luego lee `virtual_walls`, `no_go_areas` y `no_mopping_areas` de la cámara. [RobotZones](../../runtime/app/src/main/java/org/homeruntime/tv/RobotZones.java) convierte milímetros del robot a píxeles. Dreame solo guarda zonas alineadas con sus ejes, así que una zona girada se guarda como cuatro paredes virtuales cerradas y se vuelve a leer como una zona. `dreame_vacuum.vacuum_set_restricted_zone` sustituye todas las paredes y zonas: se reenvían las demás tal cual. |

## Mapa, errores y puntos de prueba

- [RobotCleaningHistory.read](../../runtime/app/src/main/java/org/homeruntime/tv/RobotCleaningHistory.java) combina las métricas del sensor y las imágenes de la cámara por fecha. Conserva una limpieza sin imagen y muestra las métricas que existan.
- [RobotToolsPanel](../../runtime/app/src/main/java/org/homeruntime/tv/RobotToolsPanel.java) coordina las pestañas, las cargas, los errores y los reintentos. [RobotMapView](../../runtime/app/src/main/java/org/homeruntime/tv/robot/ui/RobotMapView.java) solo dibuja la imagen, aplica zoom y gestiona el arrastre.
- Si no cambió el valor, se cancela el gesto o hay una escritura pendiente, la ficha evita reenviar el ajuste. Los errores se presentan en la ficha y las lecturas confirmadas siguen siendo la referencia.
- [RobotVacuumTest](../../runtime/app/src/test/java/org/homeruntime/tv/RobotVacuumTest.java), [RobotWaterTest](../../runtime/app/src/test/java/org/homeruntime/tv/RobotWaterTest.java) y [RobotToolsTest](../../runtime/app/src/test/java/org/homeruntime/tv/RobotToolsTest.java) cubren registros, opciones y rangos de agua, horarios e historial. Para la interacción, sigue la [checklist](../release-checklist.md) con datos simulados antes de operar el robot físico.

Cuando la tarea está en pausa, Reanudar limpieza vuelve a comprobar el estado de la aspiradora y usa `vacuum.start` para continuar. Omite las selecciones de habitaciones, zonas y pasadas. Si la tarea ya terminó o la pausa pertenece al lavado de la estación, no se envía la orden de limpieza.
