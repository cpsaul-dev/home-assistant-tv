# Índice de diseño y código

| Consulta | Documento |
| --- | --- |
| Jerarquía, color, tamaños y estados de Hogar | [Guía de fichas](fichas-hogar.md) |
| Referencia de Tomasa y decisiones sobre sus controles | [Ficha del robot](robot.md) |
| Funciones, datos, servicios y flujo de confirmación | [Código del robot](robot-code.md) |
| Cómo preparar un cambio de interfaz | [Plantilla de diseño](../templates/cambio-de-interfaz.md) |
| Cómo comparar la propuesta y registrar lo que pasó | [Plantilla de evaluación](../templates/evaluacion-de-interfaz.md) |
| Casos que deben repetirse en cada publicación aplicable | [Checklist de regresiones](../release-checklist.md) |
| Cambios compartidos, inventario y casos para revisión | [Handoff de auditoría visual](handoff-auditoria-hogar.md) |
| Revisión de pantallas, correcciones y cobertura por dispositivo | [Auditoría integral de Hogar 0.3.49](auditoria-hogar-0349.md) |

## Organización del cliente Android

El cliente está en [runtime/app](../../runtime/app). Los componentes reutilizables del robot empiezan en [robot/ui](../../runtime/app/src/main/java/org/homeruntime/tv/robot/ui). La ficha, el estado del dispositivo y Home Assistant siguen en el [paquete existente](../../runtime/app/src/main/java/org/homeruntime/tv). Mueve cada pieza cuando haya un caso que permita comprobar su comportamiento antes y después.

Los iconos Android van en [drawable](../../runtime/app/src/main/res/drawable), los textos del robot en [values](../../runtime/app/src/main/res/values/strings_robot.xml) y [values-es](../../runtime/app/src/main/res/values-es/strings_robot.xml), y las pruebas junto a las [pruebas Android](../../runtime/app/src/test/java/org/homeruntime/tv). Actualiza este índice y la checklist cuando cambie la estructura o una referencia aprobada.

- [Ajustes de Hogar 0.4.34 y diagnóstico de Casa Server](ajustes-0434.md)
- [Ajustes de Hogar 0.3.79](ajustes-0379.md)

[Revisión de movimiento de Hogar 0.3.83](animaciones-0383.md)

- [Al salir de casa, Hogar 0.4.35](../pruebas/hogar-0435.md)
- [Localizadores de NovaLocate, Hogar 0.4.36](../pruebas/hogar-0436.md)
