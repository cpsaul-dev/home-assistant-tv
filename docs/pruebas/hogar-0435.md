# Hogar 0.4.35 · Al salir de casa

- Pantalla y objetivo: tarjeta fija en Automatizaciones y formulario para avisar de lo que queda encendido o sin cerrar. Propuesta aprobada por Saúl el 2 de enero de 2027.
- Acciones: activar o desactivar, elegir luces, enchufes, puerta y «Solo si no queda nadie», guardar. En el aviso, «Apagar» y «Dejar así».
- Se reutilizan `automationTile`, `settingsCard`, `switchRow` y los iconos existentes.
- Home Assistant guarda y ejecuta la automatización `hogar_al_salir`. Las elecciones van en sus variables. Hogar solo comunica la salida, muestra el aviso y envía la confirmación.
- Compatibilidad: el aviso conserva el campo `count` para versiones anteriores de Hogar, y la automatización manual anterior sigue funcionando si no se guarda la nueva.

| Criterio | Prueba | Resultado |
| --- | --- | --- |
| Guardar y volver a leer las elecciones, aviso nuevo y antiguo | LeavingHomeTest | Pasa |
| Guardar, avisar, apagar, puerta intacta, sin aviso si no queda nada u otra persona está en casa | Home Assistant 2026.2.3 local con entidades de prueba | Pasa |
| Lista, formulario y selector de enchufes en móvil y tablet | Robolectric, español | Pasa |
| Salida real, aviso en pantalla bloqueada y respuesta | Móvil de Saúl | Pendiente |
| TV, letra ampliada e inglés | | Pendiente |
