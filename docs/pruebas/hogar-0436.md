# Hogar 0.4.36 · Localizadores de NovaLocate

- Pantalla y objetivo: fila «Localizadores» en «Al salir de casa» y disparador «Un localizador se queda atrás». Saúl eligió el 2 de enero de 2027 usar solo los avisos: sin ficha, mapa ni posición.
- Acciones: elegir los localizadores y guardar. Si no hay ninguno con «Avisarme si me alejo», «Abrir» lleva a NovaLocate. En el aviso, «Apagar» y «Dejar así» si queda algo encendido.
- Se reutilizan `switchCard`, `infoRow`, `categoryRow` y `ic_robot_pin`.
- Las dos apps hablan dentro del mismo móvil y comprueban el certificado de la otra. NovaLocate avisa sin datos de que algo ha cambiado y Hogar pregunta. Hogar le da la zona Casa y recibe si el objeto quedó dentro, nunca una posición.
- Home Assistant recibe el nombre y una clave del objeto en `hogar_localizador`, para los disparadores, y en `hogar_zona_casa` con `transition: forgotten`, para el aviso. Las decisiones siguen en la automatización `hogar_al_salir`.
- «Solo si no queda nadie» se aplica a luces, enchufes y puerta, no a los localizadores.
- Si un objeto ya no se oía en casa, por ejemplo en otra habitación, Hogar espera tres minutos desde la salida por si viaja con el móvil.
- Sin conexión con Home Assistant, el envío se reintenta. No hay aviso local.

| Criterio | Prueba | Resultado |
| --- | --- | --- |
| Cuándo avisar, esperar, callar y repetir; guardar y leer la elección | LocatorStateTest y LeavingHomeTest | Pasa |
| De la señal de NovaLocate al aviso, sin repetirlo, retirada al volver y olvido fuera de casa | Robolectric con NovaLocate simulado | Pasa |
| Aviso solo con objeto elegido, con y sin gente en casa, y disparador | Home Assistant 2026.2.3 local | Pasa |
| Formulario, selector, fila sin localizadores y disparador en móvil | Robolectric, español | Pasa |
| Certificados, salida real, retraso y ahorro de batería de Honor | Móvil de Saúl con las dos versiones | Pendiente |
| Tablet, letra ampliada e inglés | | Pendiente |
