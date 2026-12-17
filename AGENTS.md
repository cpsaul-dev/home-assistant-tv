# Guía para cambios en Casa

- No envíes secretos ni datos personales a MCP. Omite la operación si falla.
- Antes de modificar una pantalla, consulta el [índice de diseño](docs/design/README.md), la guía de la ficha y la [checklist](docs/release-checklist.md).
- Usa las [plantillas de cambio y evaluación](docs/templates/) para registrar la referencia, las acciones existentes, los estados y las pruebas. Marca solo lo que se haya comprobado.
- Reutiliza el tema y los datos del servidor. Organiza los componentes nuevos junto a su función y migra los existentes de uno en uno cuando el cambio los afecte.

- Guarda los disparadores, las condiciones y las acciones de las automatizaciones en Home Assistant. Hogar gestiona permisos, lecturas locales y eventos. Usa HTTPS de extremo cliente a servidor para eventos y para autenticación, incluso en la LAN. El puerto de bucle local de Casa Server se usa solo en el mismo Android.
