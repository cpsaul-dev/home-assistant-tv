# Checklist de regresiones de Hogar, Casa Server y Clean Your TV

Esta lista se mantiene junto con el código. Antes de publicar, añade a la sección correspondiente cada fallo nuevo o ajuste solicitado que no tenga una prueba equivalente. Describe cómo reproducirlo, qué se espera y en qué dispositivo se comprobó.

Marca cada control aplicable como **Pasa**, **Falla**, **Bloqueado** o **No aplica** y anota la versión, el equipo y la evidencia. Una prueba fallida bloquea la publicación del cambio afectado. Una prueba bloqueada requiere identificar qué quedó sin verificar y si existe una comprobación equivalente suficiente. La compilación sola no verifica interacciones con el mando, la cámara, la radio ni la escritura física de una etiqueta.

## Tarjetas, categorías y Habitaciones

- [ ] Con **Todo**, muestra las tarjetas del panel aunque Home Assistant informe de que están sin conexión o que su estado es desconocido. Las tarjetas ocultas explícitamente y el filtro de habitación siguen respetándose.
- [ ] Con una sola cerradura en una fila que admite varias tarjetas, el icono, el nombre y el estado se ven completos. Repite en **Todo**, en **Cerraduras** y en la burbuja del Launcher.
- [ ] Renombra un dispositivo de prueba de un nombre largo a uno corto y viceversa. El estado queda junto al nombre sin una línea vacía, los bordes redondeados siguen completos y las tarjetas de una misma fila se alinean.
- [ ] Comprueba ancho de pantalla, tamaño de texto, notch, barras del sistema y márgenes de TV. Ni título, ni botones, ni submenús ni contenido al hacer scroll quedan cortados. El foco es visible y pulsar no deforma el botón.
- [ ] Los sensores y cámaras aparecen cuando existen. Un sensor sin lectura muestra su estado y los datos auxiliares y de diagnóstico siguen fuera del panel principal. Los estados de cerradura muestran el candado correspondiente junto al texto.
- [ ] Las categorías se sitúan en **Dispositivos**, se forman por tipo y admiten editar su contenido y restaurar la selección automática. Los favoritos, el orden y las tarjetas ocultas persisten.
- [ ] Mantener pulsada una tarjeta abre su menú local. Comprueba nombre sincronizado con Home Assistant, favorito, ocultar y mover. El nombre de la casa procede del servidor y el fondo elegido se conserva al navegar.
- [ ] En móvil y tablet, comprueba que las pastillas oscuras de sensores forman una sola fila desplazable debajo de «Sensores». Arrastra dispositivos y sensores, vuelve a abrir Hogar y comprueba el orden guardado. Oculta una lectura y recupérala desde Ajustes. Verifica que las tarjetas de dispositivos conservan su tamaño.
- [ ] Llena las filas de categorías y sensores hasta que desborden. Desliza cada fila en ambos sentidos. El área desplazable llega a los bordes de la pantalla y el margen va dentro de la fila. La primera y la última pastilla se ven completas al llegar a su extremo, sin degradado lateral.
- [ ] La cortinilla de TV se abre con izquierda desde el borde y devuelve el foco con derecha o Atrás. En móvil se abre al deslizar desde la izquierda y carece de botón propio. En tablet se abre desde el lateral. Prueba el gesto Cortinilla/Atrás en un móvil con navegación gestual.
- [ ] La cortinilla tiene borde degradado suave, ocupa poco ancho, mantiene los nombres legibles y usa el mismo foco que el panel. Mantener pulsada una habitación o **Todas** abre el editor, sin botón de lápiz permanente.
- [ ] En móvil y tablet, abre Habitaciones y ciérrala con un gesto y con Atrás. Repite con una reapertura rápida. El degradado se mueve unido a la cortina y desaparece con ella, sin imagen residual. **Casa** y la pastilla **Todo** quedan alineadas y conservan el mismo margen desde el final del degradado que tenían desde el borde de la pantalla al estar cerrada.
- [ ] Filtra por una habitación y vuelve a abrir la cortina. La selección se distingue del foco con relleno azul marino y texto claro. Las demás opciones van en crema, con pastillas compactas, separación uniforme y un respiro debajo de **Todas**.
- [ ] Carga las habitaciones y reinicia Hogar con el servidor sin conexión. La cortina muestra de inmediato las últimas estancias, en el mismo orden y con sus iconos, aunque haya pasado tiempo desde la última sincronización. Reconecta, modifica una estancia y vuelve a abrir la cortina para ver el cambio. Al cambiar de servidor, comprueba que la lista corresponde a la nueva conexión.
- [ ] **Editar habitaciones** permite crear, reordenar, cambiar y eliminar. El **+** queda visible, los tipos predefinidos tienen nombre e icono y **Personalizada** deja elegir ambos. Comprueba persistencia y elimina las habitaciones de prueba.
- [ ] La guía de inicio señala controles y gestos propios de TV, tablet y móvil. Se puede saltar y reabrir. Español e inglés siguen el idioma del sistema, con inglés como respaldo.

## Fichas de Mi Kettle y Tomasa

- [ ] En Mi Kettle, con móvil estrecho y tablet, alterna ambos modos y desplaza la ficha. Las píldoras conservan tamaño y margen interior, el texto queda en una línea con el tamaño estándar y **Volver** permanece fijo abajo. Con letra grande, iconos y texto se leen completos.
- [ ] Selecciona un perfil de temperatura y mueve el deslizador. El relleno termina en el centro del indicador, que se alinea con el perfil seleccionado cuando todos están en una fila. El icono recibe el subrayado al instante, solo se pueden elegir temperaturas admitidas y un ajuste rechazado restaura el valor confirmado.
- [ ] En Tomasa, abre la ficha con una lectura lenta y simula un fallo breve al refrescar. La tarjeta conserva su tamaño, posición, último estado conocido y selección, sin parpadeos.
- [ ] En Tomasa, verifica el nombre centrado, el estado y Volver en el pie. Batería, Agua, Filtro y Depósito muestran iconos y lecturas completas. Comprueba un modelo sin sensor de filtro y abre **Consumibles** al final de la ficha.
- [ ] En un robot con cuatro modos, verifica una sola fila de cuatro botones de igual tamaño, iconos encima del texto y una única selección. Envía cada cambio y comprueba la opción exacta de Home Assistant. Con menos modos, ofrece solo los disponibles y conserva la lectura del modo actual cuando el control esté fuera de servicio.
- [ ] Cambia entre Todo, Habitaciones y Zonas y selecciona sus destinos. Comprueba 1×, 2× y 3× según el modelo. Pasadas y Potencia se apilan en filas independientes. En Potencia, las etiquetas coinciden con las posiciones y la pista se oculta en Solo fregar.
- [ ] En modos de fregado, verifica las entidades globales de volumen de agua, humedad de mopa o nivel numérico disponibles. El deslizador respeta los niveles de Home Assistant, bloquea otro envío mientras se confirma y descarta un gesto cancelado. Repite con un robot que no exponga el control de agua.
- [ ] En móvil y tablet, comprueba la jerarquía de acciones. **Iniciar limpieza** ocupa todo el ancho, **Programar** y **Mapa** abren sus pantallas, y **A la base** y **Localizar robot** conservan su servicio. Las parejas tienen igual tamaño. **A la base** se desactiva al acoplarse y Atrás permanece visible al hacer scroll. Comprueba el tema claro y oscuro.
- [ ] En **Mapa e historial**, cambia de pestaña, usa el zoom y reintenta una carga fallida. Abre limpiezas con mapa y sin él. Fecha, duración, superficie y estado reflejan los datos disponibles de Dreame. **Volver** sigue accesible al desplazarse.
- [ ] En **Programación**, edita la hora y los días, guarda, reabre y desactiva el horario semanal. Comprueba el valor persistido y el estado en Home Assistant. Si el guardado falla, el formulario conserva los cambios y permite reintentar. Repite en móvil y tablet, en español e inglés, y comprueba el foco con teclado o mando.

## Launcher y mando

- [ ] Abre **Hogar** desde el botón del Launcher junto a Ajustes, comprueba la burbuja de favoritos, cierra con Atrás y verifica que el foco vuelve al acceso original.
- [ ] Comprueba arranque en frío y reapertura de la burbuja, navegación al primer dispositivo, estados sin conexión y acceso a la app completa. Las animaciones no dejan parpadeos, líneas ni contenido tapado.
- [ ] Comprueba estilos oscuros consistentes de todas las burbujas, iconos monocromos legibles y submenús compactos de **+** y **…**. Verifica enlaces entre Hogar y Casa Server.

## Onboarding y conectividad

- [ ] Una instalación limpia muestra las dos rutas, conectar con un servidor existente o configurar uno local cuando la aplicación lo admite. La APK de cliente solo ofrece conexión.
- [ ] En un servidor existente, ejecuta descubrimiento real en la red, muestra las direcciones encontradas y abre el inicio de sesión compatible con gestores de contraseñas. Comprueba conexión por URL y reintento tras cambio de IP, sin conservar resultados de descubrimiento como actuales.
- [ ] Verifica conexión en red local y, si se cambia el acceso remoto, a través de HTTPS y Cloudflare Tunnel. Con el servidor caído, muestra un error de conexión y un reintento en lugar de una lista vacía.
- [ ] El onboarding local informa de requisitos, privacidad y desinstalación. Solo solicita permisos en contexto y muestra progreso real y errores legibles. **Abrir Home Assistant** aparece al final. El mando permite navegar la configuración inicial.

## Automatizaciones, NFC y acciones

- [ ] En móvil y tablet, comprueba el permiso de ubicación aproximada desde Ajustes y desde la confirmación de una apertura o lectura NFC que admita omitirla. Aceptar el permiso mantiene la confirmación de la acción actual. Denegarlo conserva el flujo de confirmación. Android TV no pide ubicación.

- [ ] Crea una automatización manual inocua, verifica guardado y recarga en Home Assistant, abre la lista, edita y borra la prueba. Una manual anterior sin disparadores ofrece **Añadir disparador**.
- [ ] Verifica catálogo real del servidor, disparadores de dispositivo, edición visual, selección manual y refresco tras el guardado. Conserva acciones, condiciones y disparadores existentes al editar.
- [ ] En **Añadir disparador**, «Cuando…» ofrece solo Un dispositivo, A una hora, Al llegar, Al salir y Más opciones. Un dispositivo muestra fichas por tipo con solo los tipos existentes, cada aparato con su habitación y los disparadores con nombres de Home Assistant en el idioma de la app, sin claves como «humidity › crossed threshold». Sin el flag de Labs de disparadores nuevos, luces y enchufes ofrecen «Se enciende» y «Se apaga».
- [ ] En la lista de Automatizaciones, todas las tarjetas tienen el mismo alto: los nombres largos se cortan en dos líneas con «…». En los selectores de dispositivos no aparecen entidades de configuración, diagnóstico u ocultas (por ejemplo los interruptores auxiliares de un enchufe); un aparato con varias entidades del mismo tipo sale una vez y luego deja elegir la parte. Una automatización que ya usa una de esas entidades la sigue mostrando.
- [ ] **Al salir de casa** es la primera tarjeta de Automatizaciones y aparece antes de crearla. Comprueba que se puede elegir luces, enchufes uno a uno, puerta y «Solo si no queda nadie», que al reabrirla conserva lo elegido y que sin nada elegido no guarda. Si ya existe la automatización manual de [luces al salir](luces-al-salir.yaml), la pantalla avisa y al guardar la desactiva sin borrarla.
- [ ] **Localizadores** aparece en «Al salir de casa» solo en un móvil con NovaLocate 0.17.0 o posterior. Sin ningún aviso activado allí, la fila lleva a NovaLocate. Con uno elegido, salir sin él da un solo aviso con su nombre y lo que queda encendido, también si queda alguien en casa. Si se lleva encima no hay aviso. Fuera de Casa avisa solo NovaLocate. Al volver a oírlo, el aviso sin botones desaparece.
- [ ] El disparador «Un localizador se queda atrás» crea una automatización que se ejecuta una vez por cada olvido.
- [ ] Sal de casa con luces, un enchufe elegido y la puerta sin cerrar. Llega un solo aviso. «Apagar» pide desbloquear el móvil, apaga luces y enchufes y no toca la cerradura. Con solo la puerta, el aviso no ofrece «Apagar». Sin nada pendiente, o con otra persona en casa, no hay aviso. Al volver a casa el aviso desaparece.
- [ ] Con un mando Matter de eventos (IKEA, 2026-12-20), abre Añadir disparador → Un dispositivo → Mandos, elige las luces de una habitación con «Solo las que estén encendidas» y guarda. Pulsar sube o baja el brillo un 10 %, la doble pulsación va al máximo o al mínimo, mantener cambia poco a poco y se detiene al soltar, y una luz apagada sigue apagada. Reabre la automatización y comprueba que vuelve al formulario del mando.
- [ ] En móvil, guardar una automatización NFC prepara el código y abre la escritura. Graba una etiqueta de prueba nueva y otra reutilizada, verifica aviso de sobrescritura, lectura, ejecución y confirmación según configuración. No hay menú independiente de acciones NFC.
- [ ] Lee dos veces una etiqueta NFC protegida y una etiqueta sin contraseña. La protegida solicita la clave en cada lectura. Ambas usan la sesión de Home Assistant que ya está guardada y respetan la confirmación configurada.
- [ ] Comprueba denegación de permiso, NFC apagado, etiqueta de solo lectura y pérdida de contacto. Si la acción puede abrir una puerta, comprueba que la confirmación remota y el bloqueo de pantalla siguen respetándose.
- [ ] En una cerradura compatible, los controles ofrecen **Desbloquear**, **Abrir puerta**, **Desbloquear y abrir** y **Bloquear** en los estados que corresponden. Verifica sincronización del estado, historial, capacidades de Matter y acciones en Automatizaciones. Para una prueba física usa un dispositivo de prueba o autorización explícita.
- [ ] Comprueba las notificaciones y avisos que cambie la versión, incluido el permiso, el canal y el comportamiento en silencio cuando corresponda.

## Matter, Zigbee, Bluetooth y cámaras

- [ ] En móvil, el lector Matter reconoce QR reales con la cámara trasera y permite encender y apagar la linterna cuando el dispositivo tiene flash. Comprueba poca luz, enfoque, código girado, márgenes y recorte del sistema, contraste y controles con el estilo de Hogar, además de cancelar y volver al formulario.

- [ ] Escanea un QR de Matter válido y uno ajeno, cancela y deniega el permiso de cámara. El cliente vuelve al formulario sin cerrarse y conserva la opción de código manual. Escanear no envía el alta automáticamente.
- [ ] Comprueba detección de router Thread y alta Matter con un accesorio de prueba. Verifica que Matter se reconecta tras reiniciar o actualizar sin volver a emparejar.
- [ ] Para Zigbee, prueba la ventana de emparejamiento con ZHA o Zigbee2MQTT y el coordinador Ethernet, según la instalación. Comprueba el error cuando no hay coordinador.
- [ ] Si se cambia el puente BLE, confirma que recibe anuncios de más de un tipo de dispositivo y prueba al menos un dispositivo real desde Home Assistant. Verifica Matter después de la prueba de BLE.
- [ ] Confirma en Home Assistant los adaptadores pasivo y GATT de **Puente Bluetooth**. Comprueba lectura y notificaciones con dos periféricos BLE distintos, liberación del único canal activo y que el transporte autenticado solo escucha en loopback. Valida en hardware los dispositivos que requieren vinculación Android.

- [x] Hervidor Xiaomi YM-K1501EU. Casa Server reenvía BLE y Home Assistant muestra las 13 entidades de Xiaomi Kettle BLE, con una lectura real de 21 °C, un objetivo de 50 °C y un límite de 12 h. Se revisó sin escribir ajustes ni accionar el hervidor.
- [ ] Tarjeta del hervidor en Hogar. Verificar en móvil y TV que cada dispositivo aparece como una sola tarjeta con su temperatura actual, información de estado y controles disponibles. Comprobar navegación con el mando, opciones ES/EN, valores y unidades de Home Assistant, estados sin conexión y ajuste de temperatura confirmado por una lectura posterior. «Apagar después de hervir» debe presentarse como ajuste y el inicio de ebullición debe indicarse como físico.

- [ ] Si se cambian cámaras o portero, comprueba apertura del vídeo, estado sin conexión y acciones que admita ese equipo.

## Casa Server y conservación de datos

- [ ] Verifica que Home Assistant usa los resolutores de la red activa de Android y que las integraciones con servicios externos se recuperan después de actualizar. Comprueba Met.no, el acceso a GitHub desde Marketplace y la respuesta local y pública de Home Assistant.

- [ ] Verifica que una actualización firmada migra el token guardado a Android Keystore y conserva el túnel tras otro reinicio. Prueba guardar un token nuevo, eliminarlo y distinguir un formato inválido de un rechazo de Cloudflare. Comprueba que el diagnóstico omite el token y que se retira el archivo temporal de arranque.

- [ ] En la tarjeta **Servidor**, comprueba con el mando **Iniciar**, **Detener** y **Reiniciar servidor**. El reinicio recupera Home Assistant y Matter y aplica el token de Cloudflare guardado. Comprueba el acceso por la URL pública con una conexión externa.

- [ ] Comprueba instalación limpia, espacio de disco, progreso observable, reinicio tras apagado y recuperación después de una caída. El usuario puede hacerlo desde la app y el mando en las configuraciones que se anuncian como compatibles.
- [ ] Home Assistant y Matter muestran estado y hora coherentes. Al arrancar aparece **Iniciando** en amarillo. El servidor responde en el puerto configurado y la comprobación de red distingue un fallo real de una advertencia que no corresponde al runtime.
- [ ] La actualización de la APK y la de Home Assistant preservan configuración, credenciales y dispositivos. Comprueba respaldo, recuperación de actualización fallida y que no quedan runtimes duplicados ni archivos temporales repartidos.
- [ ] Verifica almacenamiento privado, desinstalación, diagnóstico exportable y compartible y ausencia de credenciales, códigos Matter o datos personales en los informes.

## Publicación

- [ ] Registra los resultados de esta lista para las áreas afectadas y adjunta capturas actuales que no incluyan datos privados.
- [ ] Compila y verifica firma, identificador de paquete, nombre de la versión y un `versionCode` superior al de la última publicación. Prueba actualización sin borrar datos cuando el equipo ya tenga Hogar.
- [ ] Publica cada versión validada de Hogar en GitHub Releases para que llegue por Obtainium al móvil. Usa el tag `hogar-v<VERSION>`, el título `Hogar / Home <VERSION>` y el archivo `hogar.apk` firmado. Verifica que el filtro de Obtainium seleccione esa release y que su huella SHA-256 coincida con la APK local.

## Resultado de Hogar 0.3.16

- **Pasa** · Compilación release, verificación de firma y metadatos de la APK, y `git diff --check`.
- **Bloqueado** · Prueba posterior a la instalación en TCL y Google TV Streamer, pausada por el usuario. Queda por abrir el panel rápido, revisar el redondeado y la altura de una fila incompleta, confirmar el espaciado entre nombre y estado y verificar que **Todo** conserva los dispositivos sin conexión.
- **Pendiente** · Publicación en GitHub tras la comprobación en TV.

## Resultado de Casa Server 0.2.3

- **Pasa** · Actualización firmada sobre la instalación del Streamer. Shroot inicia el conector con el DNS de Android a través de su opción `--dns`.
- **Bloqueado** · El conector informa de un fallo de autenticación. La prueba externa requiere un token de conector válido y una ruta publicada.

## Resultado de Casa Server 0.2.4

- **Pasa** · APK firmada instalada como actualización en el Streamer. El arranque confirmó la migración a Android Keystore y la lectura del token migrado por el conector.
- **Bloqueado** · El conector clasificó el token anterior como formato inválido. Quedan por validar el token nuevo, la segunda lectura desde Keystore y el acceso por la ruta publicada.

## Resultado de Casa Server 0.2.5

- **Pasa** · Actualización firmada en el Streamer. El conector se registró con la credencial conservada y la URL pública respondió HTTP 200. La configuración de prueba conservó los proxies preexistentes y añadió exclusivamente el loopback IPv4.

## Orden de categorías y apertura de burbujas

- [ ] En un móvil estrecho con **Todo**, **Sensores**, **Seguridad**, **Presencia** y **Accesorios**, comprueba que las pastillas mantienen el mismo tamaño, con etiquetas en una línea y esquinas completas. Desliza horizontalmente hasta la última categoría, verifica la selección y repite con texto ampliado y en tablet y TV.
- [ ] En móvil, abre Habitaciones con el gesto desde el borde izquierdo. La cortinilla desplaza el contenido, conserva el fondo y el degradado, y devuelve el contenido a su posición al tocar fuera, elegir estancia o pulsar Atrás. Verifica que el deslizamiento de las categorías y el cierre con el mando en TV siguen funcionando.

- [ ] En el panel principal, comprueba que las categorías preceden al encabezado **Dispositivos** y que las tarjetas quedan debajo. Repite con y sin sensores, favoritos y categorías visibles.
- [ ] Abre y cierra varias veces las acciones de una cerradura con el mando y en móvil. Comprueba que la cuadrícula no salta durante la consulta inicial, que la burbuja aparece con su ancho final y que el fondo no destella. Confirma la posición del foco y verifica un error de consulta sin accionar la cerradura.
- [ ] En una cerradura de prueba, comprueba que **Abrir puerta** suelta el pestillo directamente y que **Desbloquear y abrir** desde el estado bloqueado ejecuta una sola orden de apertura y retrae el pestillo. Si falta confirmación, comprueba que el aviso no desplaza la cabecera.


## Resultado de Hogar 0.3.17

- **Pasa** · Compilación release, lint de release, firma y metadatos de la APK.
- **Pendiente** · Permiso contextual y confirmación de aperturas en móvil y tablet. Las comprobaciones de Hogar en TCL y Google TV Streamer siguen pausadas. Publicación pendiente de la validación.

## Resultado de Hogar 0.3.18

- **Pasa** · Compilación release, lint, firma, huella y metadatos. El código coloca el encabezado **Dispositivos** después de las categorías y mide cada burbuja antes de mostrarla. El enlace de importación de Obtainium admite el título, tag, versión y APK propuestos.
- **Pendiente** · Verificar la animación en los equipos y la secuencia combinada con una cerradura autorizada. El usuario confirmó que **Abrir puerta** funciona por separado y que la versión anterior solo desbloqueaba con la acción combinada. La APK de 0.3.18 está preparada localmente.

## Resultado de Hogar 0.3.19

- **Pasa** · Compilación, lint, firma y huella. Actualización en el Streamer y apertura de Hogar con el código de versión 25. La tarjeta y el editor de automatizaciones usan una única llamada de apertura para la acción combinada. El editor reconoce la secuencia de dos pasos de automatizaciones anteriores.
- **Publicado por indicación del usuario** · GitHub Releases contiene la APK firmada para Obtainium. La huella del archivo publicado coincide con la APK local. Sigue pendiente probar la acción combinada desde bloqueado con la Aqara presente.

## Resultado de Hogar 0.3.20

- **Pasa** · Compilación release, lint, firma y huella. Revisión estática de la tira de categorías y del desplazamiento de la cortinilla.
- **Pendiente** · Comprobación visual y gestos en móvil y tablet, y comprobación con el mando en TV.

## Hogar 0.3.22 · Hervidor Xiaomi

- **Pasa** · Google TV Streamer con APK de producción firmada. El mando abrió la tarjeta y aplicó 51 °C como temperatura para mantener caliente. «Actualizar estado» volvió a leer los 51 °C por Bluetooth. Se restauró y verificó el valor original de 50 °C. El hervidor permaneció en reposo.
- **Pasa** · Emulador Android móvil con APK debug y servidor simulado. La tarjeta agrupó los controles, mostró 21 °C y el editor táctil guardó 51 °C, que se leyó de nuevo desde el servidor. La captura comprobó el contraste, la jerarquía visual y el redondeo de los controles.
- **Pasa** · GitHub Releases publicó `hogar-v0.3.22` con `hogar.apk` firmado y `versionCode 28`. El título y el archivo coinciden con el filtro registrado para Obtainium y la huella SHA-256 publicada coincide con la APK local.

## Hogar 0.3.23 · Enchufes, bombillas y panel móvil

- [ ] Enchufe e interruptor. Abrir la tarjeta con toque o mando, comprobar encendido y apagado en un dispositivo de prueba y verificar el estado posterior. El estado no disponible bloquea las órdenes.
- [ ] Bombillas. Una bombilla básica solo ofrece encendido y apagado. Una regulable expone brillo, y temperatura de blanco, colores o efectos aparecen según las capacidades informadas por Home Assistant.
- [ ] Panel móvil. Los dispositivos con los mismos identificadores y orden conservan sus vistas al cambiar un estado. Las categorías siguen en una sola fila horizontal y se alinean al terminar el gesto. Los nombres largos, estados y bordes de las tarjetas se mantienen legibles.
- [ ] Sensores debajo de categorías. El nombre de la casa, el tiempo, las categorías y los dispositivos se desplazan juntos al recorrer una casa larga. El icono del tiempo acompaña a la temperatura.
- [ ] Cortinilla móvil. El deslizamiento horizontal hacia la derecha abre Habitaciones desde el centro del panel sin interceptar el desplazamiento vertical ni un gesto para retroceder en las categorías. El título se alinea con la cabecera de Casa y Todo queda debajo con margen.

**Resultado 0.3.23**. Pasaron la compilación, lint y las pruebas unitarias, y la APK firmada pasó la verificación de huella. En móvil debug con Home Assistant simulado se verificó encendido y apagado de un enchufe, lectura de brillo al 55 %, controles según la bombilla, alineación y desplazamiento horizontal de categorías, orden de Sensores, icono del tiempo, apertura de Habitaciones por gesto central y desplazamiento vertical de la cabecera. Los cambios de color, temperatura de blanco y efectos se revisaron como opciones visibles, y queda pendiente probar su escritura en bombillas reales.

## Hogar 0.3.24 · Tarjeta compacta y botón del enchufe

- [ ] Hervidor. La temperatura domina la tarjeta, el estado ocupa una línea y los ajustes conservan sus acciones en controles de dos columnas. Opciones muestra la información secundaria, la actualización y los controles Bluetooth. Probar con toque y comprobar que el editor sigue guardando el ajuste.
- [ ] Enchufe. Con una respuesta lenta, Encender y Apagar conservan posición y contraste durante el envío, sin una orden duplicada por pulsaciones repetidas. El texto sigue el estado leído del servidor.
- [ ] Casa y automatizaciones. Al recrear la actividad o abrir de nuevo Hogar, las tarjetas previamente cargadas se muestran desde la caché de esa conexión mientras se consulta el servidor. La lista de automatizaciones y su desplazamiento se restauran al recrear la actividad. Cambiar de conexión invalida la caché.
- [ ] Sensores. Mantener pulsado permite mover antes o después, ocultar y renombrar. El orden permanece al reabrir Hogar y el sensor oculto puede volver desde Tarjetas ocultas.
- [ ] Habitaciones. El icono y el texto forman un solo botón visible y el foco usa el mismo contraste que la pantalla principal. Los nombres largos tienen espacio para dos líneas.

**Resultado 0.3.24 en debug**. Pasaron el ajuste del hervidor y la expansión de Opciones. El botón del enchufe tuvo los mismos límites antes, durante y después de una respuesta simulada lenta, y cambió a Encender tras apagar. Pasaron el gesto de Habitaciones y mover y ocultar un sensor de prueba.
La lista de automatizaciones sobrevivió al segundo plano y a la recreación de la actividad sin red. En arranque en frío sin red, Hogar mostró la última Casa con sus tarjetas. Se recuperó el sensor oculto y el carrusel mostró pastillas completas en sus dos extremos.

## Hogar 0.3.25 · Deslizadores del hervidor

- [ ] En teléfono y tablet, comprobar que los deslizadores visibles muestran su valor y sus límites reales. Arrastrar temperatura y duración. Cada cambio se envía al soltar, y la lectura posterior coincide con el servidor. Un gesto táctil cancelado no cambia el valor.
- [ ] En TV, conservar el editor de pasos, el foco del mando y el panel de opciones. En todos los formatos, un hervidor fuera de línea bloquea los ajustes.
- [ ] Tarjetas por capacidad. Una integración de hervidor con otro nombre puede usar los mismos controles si publica las entidades de temperatura actual, temperatura de mantenimiento y duración bajo el mismo dispositivo. Las bombillas y cerraduras usan el dominio de Home Assistant y permiten solo los ajustes o funciones que declara la entidad.

**Resultado 0.3.25**. Con Home Assistant simulado, el hervidor de integración genérica mostró controles de temperatura y duración. Se verificaron ambos deslizadores y la persistencia tras reabrir en tamaño de móvil, y se volvió a cambiar y leer la temperatura en tamaño de tablet. Pasaron compilación, lint y pruebas unitarias. La rama de TV conserva sus editores de pasos, sin una nueva prueba física en esta versión.
Dos bombillas de prueba mostraron únicamente sus capacidades respectivas. Dos cerraduras simuladas mostraron el control de pestillo solo en la entidad que declaró esa función. No se enviaron órdenes a las cerraduras.

## Hogar 0.3.26 · Preajustes de temperatura

- [ ] En teléfono y tablet, comprobar que aparecen los preajustes reales de la entidad y que la temperatura cambia al seleccionar uno. El deslizador de temperatura queda en Personalizado y respeta los límites y pasos del dispositivo. La duración conserva su deslizador. Si el hervidor carece de preajustes, el deslizador permanece visible.
- **Pasa** · En la APK debug con servidor simulado, los cinco preajustes aparecieron como botones. Se verificaron 80 °C y 70 °C desde móvil, 90 °C desde tablet y un valor intermedio guardado desde Personalizado. La temperatura volvió a leerse del servidor en cada caso. Pasaron compilación, lint y firma.

## Hogar 0.3.27 · Acciones rápidas y varias etiquetas NFC

- [ ] En teléfono y tablet, un toque en una luz o un enchufe cambia el estado una sola vez. Mantener pulsado abre detalles y ajustes disponibles sin enviar un cambio de encendido. Desde detalles se puede crear una automatización con la entidad ya seleccionada y abrir la gestión de la tarjeta.
- [ ] En TV, pulsar OK brevemente ejecuta el toque y mantener OK abre detalles sin ejecutar el toque al soltar. Una pulsación cancelada o que pierde el foco no acciona el dispositivo.
- [ ] Una automatización acepta varias etiquetas NFC como disparadores independientes. Al guardar, Hogar permite grabar cada etiqueta pendiente o saltarla, y pide una etiqueta distinta si la anterior sigue detectándose. Los disparadores y las etiquetas previamente grabadas se conservan al editar.

**Resultado 0.3.27**. En móvil debug con Home Assistant simulado, un toque encendió y apagó el enchufe. La pulsación larga abrió los detalles sin emitir otra orden. El editor abrió la automatización con el enchufe seleccionado y Home Assistant simulado recibió dos disparadores NFC con IDs distintos. La grabación física de las etiquetas y la prueba con un mando TV físico quedan pendientes.
En tamaño tablet, la pulsación larga abrió los ajustes de brillo sin accionar la bombilla y un toque encendió la bombilla básica. Se borraron el directorio de migración temporal y la captura antigua del Streamer. Home Assistant respondió HTTP 200 después de la limpieza.

## Hogar 0.3.28 · Áreas y visibilidad de Home Assistant

- [ ] Leer áreas y miembros del servidor. Una entidad con área propia usa esa área y las demás heredan la de su dispositivo. Una entidad oculta o deshabilitada en Home Assistant queda fuera de tarjetas, sensores y cámaras. Ejecutar cambios externos y volver a sincronizar el panel.
- [ ] Desde Hogar, crear, renombrar, asignar y quitar miembros, ordenar y borrar un área de prueba. Verificar los resultados al reabrir el panel. Las habitaciones locales solo se importan al guardarlas explícitamente.
- [ ] En Android TV, la cabecera de acciones sale con la cortinilla y regresa al cerrarla. La tarjeta del hervidor muestra los controles principales. En móvil y tablet sigue disponible Opciones.
- [ ] Enchufes y luces cambian a ámbar solo cuando Home Assistant confirma el estado Encendido. Comprobar el color apagado, indisponible y el contraste de foco con mando.
- [ ] El botón + abre Zigbee, Matter y Bluetooth directamente con iconos. Bluetooth lista solo descubrimientos reales de Home Assistant y dejar la pantalla de alta no cancela un descubrimiento del servidor. Integraciones va en el menú de tres puntos.
- [ ] + y tres puntos abren burbujas del mismo estilo a la misma distancia del ancla, sin superponerse a los botones. Los botones de cabecera no proyectan sombras recortadas. La cortinilla desplaza las tarjetas de TV sin cambiar su ancho, alto ni forma.
- [ ] Favoritos está entre Sensores y Dispositivos, aparece al marcar una tarjeta y se oculta al quitar la última. La burbuja de Inicio muestra solo favoritos explícitos.

- [ ] Desde +, entrar a Zigbee, Matter sobre Thread o Bluetooth. Volver mediante botón, gesto o mando regresa a Hogar sin reabrir el selector de protocolos. El emparejamiento Matter no enlaza al registro de dispositivos.
- [ ] En Inicio, comprobar que un único sensor mantiene el ancho de una celda. Mostrar temperatura ambiente, humedad, COV, partículas y monóxido de carbono si Home Assistant expone las lecturas. El índice AQI y los sensores de hervidores reconocidos quedan fuera del resumen.

**Hogar 0.3.29**. Android Lint y las pruebas unitarias se ejecutan antes de publicar. Las excepciones de lint se limitan al despacho de eventos de Activity, a las coordenadas físicas de la interfaz y al deslizador con colores aplicados por código.
- [ ] En móvil, medir desde el borde derecho de los botones de Habitaciones hasta el inicio del título Casa. La distancia coincide con el margen izquierdo del título con la cortinilla cerrada. Confirmar que abrir y cerrar solo desplaza el contenido.
- [ ] En el editor de automatizaciones, comprobar que Añadir disparador, Dispositivo y Acción se identifican claramente. Guardar usa el azul de acción principal, mantiene contraste con foco y se desactiva durante el guardado.
- [ ] En Automatizaciones, Volver se distingue de las acciones y de Guardar mediante un gris azulado. Comprobar contraste con foco en TV y que regresa a la pantalla previa.
- [ ] En Matter, comprobar que el texto describe compartir un dispositivo conectado por Thread o Wi-Fi y que Volver usa el color de navegación. El alta Bluetooth conserva su pantalla propia.

**Hogar 0.3.30**. Compilación, lint y pruebas unitarias aprobados. Los botones Guardar y Volver superan 4,5:1 de contraste con texto blanco, también con foco.
- [ ] En la tarjeta táctil del hervidor, verificar los iconos y nombres de cada preajuste que ofrece la integración. Personalizado aplica el rango Xiaomi de 40–90 °C cuando se identifican ambos extremos, limitado por el mínimo, máximo y paso del dispositivo. No enviar ajustes al abrir la tarjeta.
- [ ] En automatizaciones con varias etiquetas NFC o varios disparadores, comprobar que cada tarjeta tiene un margen de 8 dp y que Añadir disparador no toca la última tarjeta.

La medición visual del margen en el emulador quedó pendiente debido a bloqueos de System UI. El código aplica el mismo desplazamiento que el ancho de la cortinilla y conserva el margen del panel principal.
- [ ] Con focos en sensores, cámaras y tarjetas, refrescar estados y mediciones. Las tarjetas conservan foco y posición con el mismo conjunto de entidades, y los cambios de meteo, hervidor y estado se actualizan sin reconstruir el resto.
- [ ] Abrir una automatización que ya tiene una etiqueta NFC y añadir otra. Al guardar, solo se ofrece grabar la nueva. La opción de reescritura explícita sigue funcionando. Probar escritura sobre etiqueta NDEF existente, etiqueta formateable, etiqueta de solo lectura y retirada durante la escritura. Comprobar lectura de etiquetas Casa antiguas y de formato compacto.
- [ ] Grabar una etiqueta protegida con una contraseña de al menos 12 caracteres. Probar contraseña errónea y correcta, la misma carga copiada a otra etiqueta, una instalación sin vínculo local y la lectura de etiquetas anteriores. Verificar que la validación de cercanía y confirmación de acciones sigue activa.

**Hogar 0.3.32**. Pruebas unitarias de NFC verifican contraseña incorrecta, copia a un UID distinto y compatibilidad con los formatos anteriores. La prueba de escritura física y la revisión visual completa quedan pendientes.
- [ ] Desvincular una etiqueta de Hogar con confirmación. Verificar que sus copias ya no se resuelven en ese móvil y que el disparador, otras etiquetas y el contenido de la etiqueta siguen disponibles. Guardar la automatización no debe pedir grabar la etiqueta desvinculada. Regrabar explícitamente permite usarla de nuevo.

**Hogar 0.3.33**. Lint, pruebas unitarias y compilación aprobados. Prueba con etiqueta física pendiente.
- [ ] En Google TV, verificar la cortinilla ampliada con el mando. El degradado sigue siendo visible, los botones no se recortan y las tarjetas principales solo se trasladan.
- [ ] Escanear una etiqueta de prueba con Hogar cerrado y abierto. Confirmar que Home Assistant recibe tag_scanned con el mismo tag_id del disparador y que se ejecuta una acción inocua.

**Hogar 0.3.34**. En móvil emulado, 32 px de margen con la cortinilla abierta y cerrada. Se recorrieron el selector de protocolos, la pantalla Bluetooth, la pulsación larga de un enchufe simulado y el regreso desde segundo plano. En el Streamer se comprobó la navegación de Habitaciones, Matter y el editor y selector de disparadores en 0.3.33. La prueba HTTP de NFC confirmó la ruta tag_scanned y el ID del disparador. La lectura de una etiqueta física y las transiciones de accesorios reales quedan pendientes.

## Casa Server 0.2.11 · Recuperación de Core

- [ ] En un arranque con Matter instalado, verificar estado amarillo mientras inicia y verde tras el primer WebSocket válido. Repetir con Reiniciar servidor y comprobar que la respuesta del proceso anterior no complete el arranque nuevo.
- [ ] Confirmar que Home Assistant mantiene el puerto 18127 y que un reinicio de Core usa la misma configuración y emparejamientos.
- [ ] Simular un Core que pierde su escucha pero conserva el supervisor Shroot. Comprobar que, transcurrido el margen de recuperación, Casa Server registra la fase de Core, detiene el proceso y relanza únicamente Core.
- [ ] Confirmar que una parada explícita no vuelve a iniciar Core y que un reinicio limpio deja terminar el guardado de datos antes de aplicar el plazo del supervisor.
- [ ] Instalar una integración que solicite reiniciar desde Home Assistant. Verificar que Casa Server registra el reinicio solicitado, Core vuelve al mismo puerto y carga la configuración guardada.
- [ ] Abrir **Configurar** en Xiaomi Home. El asistente debe llegar al inicio de sesión mientras Core sigue respondiendo. Repetir tras reiniciar y comprobar que el alta muestra las bombillas de la cuenta.
- [ ] Abrir **Alexa Devices** en Casa Server. Verificar que carga el formulario, completar el inicio de sesión con el código de la app de autenticación y comprobar qué sensores del Amazon Air Quality Monitor aparecen.
- [ ] Abrir **Dreame Vacuum** con sus dependencias sin instalar. Verificar que el entorno admite el paquete precompilado de `mini-racer`, que V8 ejecuta una expresión de prueba y que el asistente carga sin HTTP 500.

**Casa Server 0.2.12**. Comprobados en el Streamer el arranque en amarillo de ambos servicios, Matter en marcha antes que Core, HTTP 200 en Core y WebSocket 101 en Matter. El botón Diagnóstico creó un informe en Descargas y se validaron sus nueve registros estructurados, sin volcar datos privados ni registros brutos. Queda por observar un nuevo fallo espontáneo con la supervisión habilitada.

**Casa Server 0.2.13**. Los marcadores de arranque y cierre delegan la escritura de disco al ejecutor de Home Assistant. Verificación local de ambos callbacks y firma completadas. La traza de DHCP discovery/Scapy muestra un permiso denegado en la apertura del socket de red tras el arranque. No identifica la causa de la caída anterior ni una excepción de Xiaomi Home.

**Reinicio solicitado por Home Assistant en 0.2.13**. El Streamer registró `stopping_restart`, `exited_restart`, salida 100 y `core_restart_requested`. Core volvió a responder en su puerto en 67 segundos y publicó `running` en 132 segundos. Matter respondió durante el reinicio. Al abrir el asistente de Dreame tras el reinicio, Core leyó sus requisitos e intentó instalar `mini-racer`.

**Casa Server 0.2.14**. Una prueba aislada en el Streamer reprodujo el fallo nativo de `psutil.net_if_addrs()` que invoca Xiaomi Home después de comprobar conectividad. La llamada directa a `getifaddrs()` devolvió `EACCES`. El código de psutil 7.2.2 intenta liberar un puntero sin inicializar al tratar ese error. El adaptador de Casa Server usa las direcciones y los prefijos de la conexión activa de Android. Se verificaron IPv4, IPv6 y loopback en el Streamer, incluida la lectura desde un hilo del ejecutor de Python. La prueba se ejecutó sin credenciales de Xiaomi.

La APK firmada se instaló como actualización sin borrar datos. El primer arranque agotó el plazo del paso de red mientras se importaba el laboratorio. Tras pausar esa importación y reintentar, Core volvió al puerto configurado y Matter respondió en loopback.

En una copia aislada de la misma versión en el Streamer, Xiaomi Home abrió los formularios de consentimiento y configuración de la cuenta. Alexa Devices abrió el formulario de inicio de sesión. Core devolvió HTTP 200 después de ambos recorridos. Queda la comprobación con cuentas reales y accesorios.

**Dreame Vacuum**. El instalador de Core intentó compilar `mini-racer 0.14.1` y devolvió HTTP 500. En el Streamer, el paquete precompilado oficial necesitó `gcompat` para cargar V8. Tras añadirlo solo en el laboratorio, V8 evaluó correctamente `2+2`. Queda pendiente instalar esa dependencia mediante el flujo habitual y comprobar que el asistente de Dreame se abre.

**Hogar 0.3.35**. En un emulador de teléfono con Home Assistant simulado se verificó la fila única de pastillas oscuras, el arrastre de un sensor y un dispositivo, la conservación de ambos órdenes tras cerrar y volver a abrir la app y el ocultamiento de una lectura. Las dimensiones de las tarjetas de dispositivos siguen definidas por el mismo layout.

## Hogar 0.3.36

- [ ] Las pastillas de sensores muestran un icono y su valor. El lector de pantalla conserva el nombre completo. Los dispositivos no disponibles se distinguen por el color.
- [ ] Los estados de dispositivos no aparecen debajo de la cabecera. Los bordes de las tiras horizontales se desvanecen mientras hay contenido fuera de la vista.
- [ ] La tarjeta del hervidor muestra los perfiles en un único selector. El ajuste manual aparece cuando la entidad expone una temperatura editable. La tarjeta queda sin «Opciones» ni controles de diagnóstico.

**Resultado 0.3.36.** Compilación debug y release, pruebas unitarias, lint y firma verificados. El emulador Android mostró los valores de sensores con su descripción accesible y un dispositivo no disponible. La prueba del hervidor abrió el selector único, eligió 80 °C en el servidor simulado y comprobó que el ajuste manual respetaba los límites de 40–90 °C. El emulador se apagó al acabar. Queda pendiente la comprobación visual en equipos físicos.

## Casa Server 0.2.16

- [x] Actualizar conservando la instalación. Home Assistant y Matter devolvieron HTTP 200 después de instalar la APK firmada en el Streamer.
- [x] Resolver y verificar por SHA-256 los 28 wheels añadidos para las integraciones comunitarias en Linux ARM64 con Python 3.14.
- [ ] Completar el alta con cuentas o equipos reales de cada integración. El arranque del servidor y la prueba de MiniRacer no validan por sí solos el inicio de sesión de Dreame.

## Hogar 0.3.37 · Robots aspiradores

- [ ] La tarjeta funciona con una entidad `vacuum` de Home Assistant sin depender de un fabricante concreto.
- [ ] Las entidades visibles del robot aparecen en sus detalles. Las entidades ocultas en Home Assistant se respetan y los dispositivos independientes mantienen sus tarjetas.
- [ ] La batería y el estado aparecen en la tarjeta. Los botones se ajustan a las capacidades y al estado del robot.
- [ ] Las órdenes de limpieza, pausa, regreso y aspiración se dirigen a la entidad principal. El mando y el desplazamiento del detalle se deben verificar en dispositivos físicos.

**Resultado 0.3.37.** Compilación, lint, pruebas unitarias y firma verificados. En el emulador Android, el robot simulado apareció una sola vez. Batería, consumibles y ajustes quedaron en sus detalles. Las entidades ocultas siguieron ocultas y un interruptor independiente conservó su tarjeta. El simulador recibió las órdenes de iniciar, pausar, cambiar la potencia y volver a la base. Queda pendiente comprobar el mando y el robot en equipos físicos.


## Hogar 0.3.38 · Filas de categorías y sensores

- [ ] En un móvil con suficientes categorías y lecturas para desbordar la pantalla, deslizar ambas filas hasta cada extremo. El área de desplazamiento llega a los bordes. Las pastillas entran y salen al desplazar con un fundido suave en el borde físico, y la primera y la última se ven completas en su extremo del recorrido. La fila conserva la posición al soltar.


## Hogar 0.3.39 · Habitaciones, Tomasa y Mi Kettle

- [ ] Abrir Habitaciones con el gesto en móvil y tablet. Comprobar que el degradado conserva su posición durante la transición y que la estancia activa se distingue del foco.
- [ ] En Tomasa, verificar las alturas de los controles y que al pulsar **Iniciar limpieza** sin una habitación o zona seleccionada se muestra el aviso. Seleccionar una habitación y comprobar que el robot recibe el número de pasadas indicado.
- [ ] En Mi Kettle, comprobar en español que ambos modos caben en una línea, que los perfiles conservan la alineación con letra grande y que el perfil de 100 °C solo está habilitado cuando la entidad admite ese valor.

## Hogar 0.3.40 · Apertura de la ficha del hervidor

- [x] Abrir la ficha con una lectura simulada lenta en móvil. Las dos opciones de calentamiento mantienen el ancho, la altura y la posición antes y después de confirmar la conexión, incluso con letra grande. El texto y el icono de cada opción se leen completos.
- [x] Comprobar la pista de temperatura durante la apertura y con un valor de mantenimiento entre perfiles. La pista se dibuja entera y el valor real sigue visible.
- [x] En una pantalla corta, desplazar toda la ficha hasta que se vea completa la tarjeta de mantenimiento y aparezca «Volver». Comprobar que ambos aparecen completos también en tablet.

En el emulador, con móvil compacto, letra al 160 % y formato tablet, se comprobó la ficha en español. En móvil se confirmó que los botones conservan su posición durante una lectura lenta, que la pista aparece entera con un ajuste de 55 °C y que la tarjeta inferior y «Volver» quedan visibles al desplazar. Compilación debug y release, lint, 11 pruebas unitarias y firma verificados.

## Hogar 0.3.41 · Estado y modos del robot

- [x] Abrir la ficha con el selector de Home Assistant lento. El modo conocido aparece seleccionado desde la apertura. Si el selector está fuera de servicio, mostrar el modo que informa el robot de forma consultiva.
- [x] Cambiar de modo desde la app y comprobar que la orden usa la opción exacta de Home Assistant. Verificar los modos de solo fregar y aspirar antes de fregar cuando se ofrecen.
- [x] Comparar el diseño antes y después de refrescar. La ficha mantiene la posición y los depósitos aparecen en una sola fila de indicadores, sin marcos y con nombre y estado accesibles.
- [x] Verificar en español los estados de depósitos y los nombres de potencia. Comprobar una lectura lenta y una lectura fallida sin perder la última selección conocida.

Emulador en español con Home Assistant simulado. Las capturas confirmaron el modo seleccionado durante la lectura lenta y la fila de depósitos sin marcos. Se verificaron los límites de los botones durante una actualización periódica, el texto accesible de los depósitos y la orden de solo fregar. Durante un fallo de lectura se conservó el modo visible. Al quedar inhabilitado el selector, se mostró el modo que informa el robot sin habilitar la escritura. Compilación, lint, 12 pruebas unitarias y firma verificados.

## Hogar 0.3.42 · Ajustes rápidos del hervidor y programación del robot

- [x] Comprobar que el selector del hervidor marca y subraya el perfil antes de recibir la respuesta del servidor y recupera el último valor confirmado si se rechaza el ajuste.
- [x] Guardar, reabrir y desactivar un horario semanal de limpieza mediante la API de automatizaciones con Home Assistant simulado.
- [x] Abrir el mapa actual y una limpieza anterior desde sus entidades Dreame simuladas. El historial muestra los datos de superficie y duración de esa limpieza.
- [x] Verificar compilación release, lint, 14 pruebas unitarias, firma y actualización de 0.3.41 a 0.3.42 en el emulador sin reinstalación.

## Hogar 0.3.43 · Estabilidad de las tarjetas y cortina de Habitaciones

- [x] Comprobar el relleno bajo el indicador del hervidor y que el texto de los modos conserva margen dentro de la píldora activa. «Volver» sigue visible al desplazar la tarjeta.
- [x] Simular un fallo breve al leer el robot y comprobar que el tamaño de la tarjeta y el último estado visible se conservan.
- [x] En móvil y tablet, comprobar que el degradado se mueve con la cortina y que «Casa» y «Todo» conservan su margen desde el final del degradado. Verificar el cierre por gesto y con Atrás.
- [x] Verificar compilación release, lint, 14 pruebas unitarias, firma y actualización de 0.3.42 a 0.3.43 en el emulador sin reinstalación.

## Tomasa · Mapa, historial y programación

- [x] En móvil y tablet, alternar entre el mapa actual y el historial con «Volver» siempre accesible. Verificar los controles de zoom y el reintento después de un fallo del mapa.
- [x] Abrir una limpieza con mapa y otra sin él. Comprobar fecha, superficie, duración y estado según lo que informa Dreame.
- [x] Editar y guardar los días, reabrir el horario y desactivarlo en Home Assistant. Forzar un fallo de guardado y comprobar que el formulario conserva los cambios.
- [x] En tablet con la interfaz en inglés, cambiar la hora, confirmar el valor en Home Assistant y comprobar el foco de teclado en el mapa y las etiquetas del historial.
- [ ] Repetir las comprobaciones con el robot físico conectado.

Pruebas visuales y flujos completos en el emulador con Home Assistant y Dreame simulados. Pasaron las 14 pruebas unitarias y el lint de Android.

## Hogar 0.3.44 · Caché de Habitaciones e interfaz de Tomasa

- [x] Reiniciar Hogar con Home Assistant simulado fuera de línea y abrir Habitaciones. La lista conserva el orden. Renombrar una estancia al reconectar y comprobar que el nombre actualizado aparece también tras otro reinicio sin conexión.
- [x] Cambiar a un segundo servidor simulado. Las habitaciones de la conexión anterior quedan fuera de la cortina y la lista del nuevo servidor se muestra cuando responde.
- [x] Ejecutar las comprobaciones de mapa, historial y programación de Tomasa descritas arriba en móvil y tablet con el servidor simulado.
- [x] Compilar la APK release, ejecutar las 16 pruebas unitarias y lint, verificar la firma e instalar sobre la 0.3.43 sin reinstalar en el emulador.

## Hogar 0.3.45 · Accesos de Tomasa

| Fallo visible en la captura | Criterio y resultado de la propuesta |
| --- | --- |
| Los cuatro modos parecen dos selectores independientes y el último ocupa más espacio. | **Pasa** con el robot simulado. Los cuatro modos forman un solo grupo en dos filas de igual altura. Se ve una selección y Home Assistant simulado recibe la opción exacta al cambiarla. |
| Programación y Mapa e historial parecen texto suelto. | **Pasa** en las dos pantallas. Los accesos tienen las mismas dimensiones y espaciado. La acción principal conserva el ancho completo y A la base queda desactivada al estar acoplado. |
| Volver queda fuera de la zona visible. | **Pasa** en móvil y tablet simulados. Sus coordenadas se mantienen al desplazar la tarjeta. |

En el móvil simulado se abrieron Programación y Mapa e historial desde la ficha. Los estados de depósitos se mantuvieron en una sola fila y el lector de pantalla conservó sus nombres. Pasaron las 16 pruebas unitarias y el lint. Queda por repetir esta evaluación visual en un dispositivo físico.

## Tomasa · Referencia compacta y ajuste de agua

| Criterio | Resultado |
| --- | --- |
| Cabecera fija, estados en una fila y cuatro modos del mismo ancho | Comprobados en el emulador con móvil de 320 dp en tema claro y tablet en oscuro. En móvil estrecho, Habitaciones cabe en una línea. |
| Pasadas, potencia y fregado | Home Assistant simulado recibió los cuatro modos, las cuatro potencias, una limpieza de habitación con dos pasadas y una limpieza de zona con tres. El agua cambió en el servidor y Solo fregar ocultó la potencia. |
| Acciones y herramientas | El servidor simulado recibió A la base y Localizar. Se abrieron Programar y Mapa desde la ficha. La cabecera conservó el acceso Atrás al desplazar la tarjeta. |
| Aspirador físico | Pendiente de comprobación. |

## Hogar 0.3.46 · Tomasa y fondo de TV

Referencia: ficha de Tomasa con cabecera fija e indicadores en una fila. En Inicio de TV, el fondo debe ser estático y el foco de categoría debe conservar la tarjeta completa después de cambiarlo.

| Criterio observable | Prueba | Resultado | Evidencia |
| --- | --- | --- | --- |
| Fondo estático y categorías alineadas tras cambiar de paisaje. | Diseño de TV activado en una APK de prueba; cambio de paisaje, vuelta a Inicio y navegación con mando virtual. | Pasa | Capturas en el emulador con Home Assistant simulado. |
| Cabecera fija, cuatro modos en fila, Pasadas en línea y Programar junto a Mapa. | Abrir la ficha en móvil y tablet y recorrer Programar, Mapa y Consumibles en móvil con datos simulados. | Pasa | Capturas de la compilación combinada en ambos tamaños. |

La compilación de lanzamiento, Lint, las 18 pruebas unitarias y la verificación de firma y huella pasaron. Queda pendiente repetir el recorrido de TV en hardware.

## Base visual compartida de Hogar

- [ ] En Tomasa y Mi Kettle, cambiar entre tema claro y oscuro y comprobar superficie, textos secundarios, selección, foco y deshabilitado. Con letra ampliada, validar que ambos modos del hervidor siguen en la misma fila.
- [ ] Abrir Programar, Mapa y Consumibles desde Tomasa. Comprobar que conservan las acciones, el contraste del panel y el regreso a la ficha.
- [ ] Revisar el orden del foco con mando en Inicio y Automatizaciones. Comprobar que el menú de cada automatización se distingue de Ejecutar y que el listado de móvil se organiza en una columna con letra ampliada.
- [ ] Abrir el escáner Matter en un móvil con cámara. Verificar contraste del visor y que Atrás y Linterna conservan su sitio.
- [ ] En Ajustes e Integraciones, comprobar que Diagnóstico, Licencias, Red, el detalle de una integración y el registro Matter usan los paneles de Hogar. Verificar el cierre, el foco de mando y el desplazamiento del texto largo.

## Revisión de Hogar 0.3.47

- [ ] En Inicio, comprobar que el foco de mando deja el fondo de las pastillas de sensores oscuro y solo añade un contorno. Comprobar el color sobre dos fondos distintos.
- [x] Las tarjetas completas conservaron ancho y altura entre filas en el Streamer. La cortinilla desplazó seis tarjetas sin escalarlas.
- [x] En el Streamer se recorrieron categorías, sensores y el menú de Inicio. Atrás devolvió el foco a la tarjeta en Tomasa y el hervidor. Automatizaciones abrió con el foco en Nueva automatización.
- [ ] Escanear un QR de Matter con cámara real. Omitido en esta revisión por indicación del usuario.
- [x] El Streamer mostró 16 px de separación bajo Sensores y Dispositivos.
- [x] En el Streamer se comprobó que las luces de dormitorio no muestran el sufijo «Light». La simulación y las pruebas unitarias verificaron que el LED auxiliar queda fuera y que se conservan las acciones independientes y los nombres personalizados.
- [x] En la APK firmada del Streamer se comprobaron tres tarjetas en «No disponibles», debajo de los dispositivos activos.
- [ ] Simular la reconexión de un dispositivo favorito y comprobar que vuelve a Favoritos.
- [x] En móvil emulado, los sensores y las categorías muestran pastillas nuevas enteras al deslizar. El foco de mando conserva la pastilla completa en el Streamer.


## Hogar 0.3.48 · Fichas crema

- [x] En modo claro y oscuro, Tomasa, Programar y Enchufe mostraron la misma superficie crema en el emulador.
- [ ] Comprobar la superficie de Mapa y del selector de hora en ambos modos.
- [x] En modo claro y oscuro, las tarjetas y las confirmaciones de Automatizaciones son crema y se conserva visible el paisaje de Hogar.
- [ ] Abrir una ficha de enchufe desde el acceso rápido de Inicio y verificar el contraste con el panel del launcher.


## Hogar 0.3.49 · Revisión integral de interfaz

- [x] En el móvil emulado, Tomasa mostró el título sin controles en la cabecera, los cuatro indicadores, las acciones y Volver fijo al desplazar. Consumibles abrió desde el final de la ficha.
- [x] Los cuatro modos de Tomasa conservaron el mismo ancho y alto en móvil y tablet con letra al 125 %. Consumibles abrió en ambos perfiles.
- [ ] Abrir Programar y Mapa con datos del robot real.
- [x] Mi Kettle conservó la superficie crema, Volver y ambos modos del mismo tamaño en móvil oscuro y tablet clara.
- [x] Integraciones, Automatizaciones y la confirmación de ejecución abrieron en el móvil emulado. El mando alcanzó Automatizaciones y restauró el foco al regresar de las fichas del hervidor y del robot.
- [ ] Comprobar alturas por fila de Integraciones y Automatizaciones con títulos largos y letra ampliada.
- [x] Sensores y categorías se desplazaron en ambas direcciones desde las pastillas y conservaron los elementos visibles tras soltar. Habitaciones abrió desde fuera de las filas y cerró con Atrás.
- [x] Se alcanzaron ambos extremos de las dos filas con el gesto iniciado dentro de Hogar. Primera y última pastilla quedaron enteras y la posición se mantuvo tras soltar. Android conserva el gesto Atrás en la zona reservada del sistema.
- [x] Streamer con APK firmada. Sensores y Dispositivos conservaron el mismo margen de 16 px. El foco conservó el fondo oscuro de las pastillas y Habitaciones desplazó seis tarjetas sin alterar su tamaño.

## Hogar 0.3.50 · Pantallas de dispositivo en móvil

El hervidor y Tomasa pasan a pantalla completa en teléfono. La referencia de colores y controles sigue en la [guía de fichas](design/fichas-hogar.md). Los estados, capacidades y servicios de Home Assistant se comparten con las fichas de tablet y TV.

- [x] En teléfono emulado, ambas pantallas cubrieron el fondo y respetaron las barras del sistema. Volver quedó fijo al desplazar y Atrás devolvió a Inicio.
- [x] En teléfono a 320 dp, con letra al 130 %, los selectores de zona, modo y pasadas de Tomasa y el de calentamiento de Mi Kettle mantuvieron sus opciones alineadas. Las etiquetas largas se ajustaron en varias líneas.
- [x] Tomasa mostró las cinco lecturas juntas, incluido el detergente. Se comprobó la apertura de Programar y Mapa con datos simulados y que A la base y Localizar siguieran visibles.
- [x] El servidor simulado recibió y confirmó el nuevo modo de calentamiento.
- [x] En tablet emulada con letra al 125 %, ambas fichas conservaron la presentación de burbuja y el retorno a Inicio.
- [ ] Revalidar en hardware Android TV el foco de mando con la nueva banda de cinco lecturas.

La compilación de depuración y producción, Lint y 20 pruebas unitarias pasaron. Las lecturas y los controles se probaron con un servidor ficticio.

## Hogar 0.3.51 · Ring y detección de humo

- [x] En el emulador, Ring agrupó una cámara, timbre, movimiento y batería en una sola ficha. Las pruebas unitarias comprobaron entidades ocultas, caché y el caso de Intercom sin cámara antes del primer evento.
- [x] En el emulador se comprobaron Sin humo, Humo detectado y No disponible con un sensor de prueba. La clasificación usa la clase de dispositivo publicada por Home Assistant.
- [ ] Con hardware real, comprobar qué eventos y transmisiones expone el modelo Ring. La ficha abre la vista en directo de Home Assistant cuando existe.
- [ ] Verificar el flujo de avisos de timbre y humo con el móvil bloqueado antes de considerarlo operativo en Hogar.

## Hogar 0.3.52 · Hora de ventilación

- [x] En Ajustes → Recordatorios para ventilar, elegir una hora diaria y comprobar que el próximo aviso se actualiza en la zona horaria del hogar.
- [x] Cambiar una hora ya guardada y comprobar que Android sustituye la alarma anterior.
- [x] Desactivar y reactivar los avisos y comprobar que conservan la hora elegida. Comprobar la vuelta al horario por estación.
- [x] Verificar el cálculo al cruzar la medianoche, un cambio de estación y un cambio de hora del hogar.

Emulador con Home Assistant ficticio en Europe/Vienna. Se comprobaron los horarios registrados en Android al activar y al editar el aviso. Lint y 26 pruebas unitarias pasaron.

## Hogar 0.3.53 · Pantalla de Ring

- [x] En un móvil, la ficha de Ring ocupa toda la pantalla y Volver queda en el pie. Los horarios de actividad y la batería mantienen la alineación.
- [x] En Ring Intercom Audio, mostrar Abrir Ring si la aplicación está instalada y respetar la ausencia de cámara.
- [x] En una entidad Ring con cámara, mostrar Ver en directo. El audio de un telefonillo Ring Intercom se atiende en la app oficial.

Se verificó en móvil y tablet emulados con Home Assistant ficticio, letra ampliada y una app Ring de prueba para comprobar el lanzamiento. El audio real queda a cargo de Ring.

## Hogar 0.3.54 · Reconexión, proximidad y acciones rápidas

- [x] En el emulador, al pasar de Wi-Fi a datos con Home Assistant temporalmente inaccesible, se conservan las tarjetas, incluidos los datos guardados al reabrir la app. Cuando vuelve a responder, el panel actualiza la conexión automáticamente.
- [x] En el emulador, el toque corto abre las fichas de Tomasa y Ring. La pulsación larga inicia la limpieza completa y, sin biometría inscrita, Ring no envía la orden de apertura.
- [ ] Con biometría inscrita, verificar la aceptación y cancelación con Ring y cerradura.
- [ ] La notificación de proximidad solo se ofrece para la cerradura calibrada en ese móvil. Verificar señal junto a la puerta y en el pasillo con el hardware real, además de cancelar y aceptar la autenticación.
- [ ] Validar en un móvil real la transición Wi-Fi a datos con la URL HTTPS configurada.

## Hogar 0.3.55 · Pastillas, Tomasa y Automatizaciones

- [x] En un móvil estrecho emulado, deslizar hacia la última categoría y soltar. Su contorno debe verse entero antes de tocar otra pastilla. Volver también al extremo inicial.
- [x] En Tomasa con Home Assistant ficticio, comprobar que zona y pasadas comparten la altura de las pastillas de Inicio. Potencia y agua comparten los extremos de la pista. Los valores mínimo, máximo y el paso de agua provienen de Home Assistant.
- [x] En Automatizaciones, comprobar una sección con una sola tarjeta. Su altura se ajusta al título, el estado y los controles.
- [x] En un móvil emulado compatible, abrir Automatizaciones → Añadir disparador → Proximidad Bluetooth. Se pudo seleccionar una cerradura y volver al borrador conservando su nombre.
- [ ] Verificar la calibración y el alcance del aviso junto a la cerradura real.

## Hogar 0.3.56 · Luces, visibilidad y Tomasa

- [x] Mostrar una luz principal con nombre parecido al de un indicador. El indicador auxiliar registrado sigue oculto.
- [x] En una luz blanca regulable, ajustar el brillo desde la propia ficha y verificar el valor enviado.
- [x] Crear un grupo con dos luces desde Añadir, confirmar el alta del grupo en Home Assistant y que las dos luces siguen disponibles por separado.
- [x] Ocultar una tarjeta, volver a abrir Hogar y restaurarla desde Tarjetas ocultas. Verificar los dos cambios en el registro del servidor, además de una entidad que ya se había ocultado desde Home Assistant.
- [x] En el móvil, abrir Tomasa y comprobar el mapa publicado por el robot. Entrar a Opciones de limpieza, verificar que Pasadas y habitaciones tienen menor altura que Zona y que el valor de humedad se envía al soltar. Volver y comprobar que la habitación elegida sigue seleccionada.
- [ ] Verificar mapa, detección de lámparas y visibilidad sincronizada con los dispositivos físicos de la casa.

- [x] En el hervidor, los deslizadores comparten el margen horizontal. El extremo del selector envía 85 °C con el modelo simulado, y el texto de mantenimiento desaparece al seleccionar una pastilla.
- [x] Smart Lock e Interfono abren fichas compactas con el nivel de batería. Atrás de Android cierra las fichas móviles. En Tomasa cierra primero las opciones y vuelve al mapa.
- [x] Verificar actualización de Automatizaciones sin botón manual y un botón Ejecutar contenido en una fila con una sola tarjeta.
- [x] En el móvil, abrir Editar orden desde los tres puntos, arrastrar dos tarjetas y salir con Atrás.
- [x] En el emulador, activar Avisos de batería, notificar al bajar al 20 % o menos, omitir un accesorio oculto y retirar el aviso cuando el nivel se recupera al volver al primer plano.
- [ ] Verificar la comprobación periódica de batería en reposo en un teléfono físico.

## Hogar 0.3.57 · Fichas, primer plano y proximidad

- [x] Con una luz blanca regulable simulada, mantener pulsada la tarjeta y comprobar el icono junto al estado y el deslizador visible al abrir. Verificar una sola llamada de servicio al soltar.
- [x] Con Tomasa en un móvil emulado, abrir el visor desde la vista previa y comprobar que el botón Mapa se oculta. Sin cámara registrada, comprobar que el botón sigue disponible.
- [x] Abrir Opciones de limpieza con un Dreame simulado y comprobar el modo seleccionado, las pasadas y que las pistas de potencia y agua comparten los extremos. Atrás cierra la hoja y regresa al mapa.
- [x] Abrir el editor desde una ficha y comprobar que «Añadir disparador» tiene icono, borde y menor altura.
- [x] En el emulador, volver a primer plano con Seguridad seleccionada y comprobar que se conserva la categoría. Pulsar Desbloquear sin biometría inscrita y verificar que no llega ninguna orden al servidor simulado.
- [x] Verificar con pruebas unitarias que la proximidad requiere dos muestras fuertes, tolera una lectura débil aislada y caduca a los 15 segundos sin señal fuerte.
- [ ] En un móvil físico, calibrar en la puerta, confirmar que no hay aviso a distancia y comprobar la vuelta tras alejarse. Probar confirmación biométrica con señal reciente, antigua y ausente, y cancelar al salir de Hogar.
- [ ] Comprobar la continuidad visual y los avisos al cambiar de Wi-Fi a datos mientras Hogar está en segundo plano en el móvil físico.

## Hogar 0.3.58 · Selector de temperatura de Mi Kettle

- [x] Con los cuatro preajustes en una fila en el móvil emulado, comprobar que el tirador queda bajo el preajuste seleccionado y que ambas pistas conservan sus márgenes. Tocar el deslizador bajo cada preajuste y comprobar que el servidor simulado recibe 40, 60, 75 y 85 °C.
- [ ] En un móvil físico, verificar que el aviso BLE de la cerradura aparece al acercarse y se retira al alejarse. Desde lejos, comprobar que Hogar pide huella y confirmación y que cancelar evita la apertura.
- [ ] En un móvil físico, comprobar que las tarjetas no desaparecen ni parpadean al pasar de Wi-Fi a 5G, cambiar de pantalla o cerrar una ficha.

## Hogar 0.3.59 · Botones de temperatura de Mi Kettle

- [ ] En Mi Kettle, comprobar que cada botón de temperatura envía su valor una sola vez, que el valor seleccionado se distingue y que se mantiene visible el ajuste actual si no coincide con los preajustes.
- [ ] Con pantalla estrecha o letra ampliada, comprobar el selector en dos filas y que el deslizador de duración sigue operativo. Pruebas visuales aplazadas a petición del usuario.

## Hogar 0.3.60 · Disponibilidad de luces y estación de Tomasa

- [ ] En una luz abierta, hacer que Home Assistant publique `unavailable`. Comprobar que la ficha indica «No disponible» sin cerrarla y que vuelve a mostrar el estado al reconectar.
- [ ] En Tomasa, revisar la alineación de los iconos y comprobar que la hoja de opciones abre con tirador, permite desplazar el contenido y se cierra con Atrás.
- [ ] En Tomasa física, volver a la base durante la limpieza. Confirmar que «Secando las mopas» aparece cuando la integración informa del secado, y contrastar el aviso audible con la voz instalada.

## Hogar 0.3.61 · Disparador de cercanía y estado de Tomasa

- [ ] En un móvil con una cerradura Bluetooth calibrada, añadir Proximidad Bluetooth al bloque «Cuándo» y guardar. Comprobar el disparador de evento en Home Assistant. Acercarse, tocar el aviso y confirmar con biometría. Verificar que se ejecuta la acción elegida y que cancelar la biometría no envía el evento.
- [ ] Comparar el estado de Tomasa en Hogar y Dreamehome durante el retorno, secado y carga. Verificar tanto la ficha como la tarjeta de Inicio.

## Hogar 0.3.62 · Confirmación a distancia y trazas

- [x] Con huella y cerradura simuladas en el emulador, tocar el extremo de la barra dejó el botón desactivado. Deslizar hasta el final habilitó el botón y pulsarlo envió una sola orden `lock.open`.
- [x] Compilación, lint y pruebas unitarias.
- [ ] En un móvil físico, verificar Bluetooth y ubicación activada o denegada. En Home Assistant, contrastar las trazas de una condición cumplida y otra incumplida. Comprobar la ruta NFC y el acceso al navegador con la sesión real.

## Hogar 0.3.63 · Actividad de Tomasa

- [x] En pruebas de regresión, comprobar que la limpieza activa supera indicadores de base atrasados y que el secado prevalece sobre un aviso de lavado residual.
- [ ] En la Tomasa física, comparar la ficha y la tarjeta con Dreamehome durante aspiración, fregado, lavado y secado.

## Hogar 0.3.64 · Puerta y proximidad

El widget «Puerta» abre la ficha de la cerradura visible asociada a la proximidad o, si todavía no hay asociación, la única cerradura visible en Inicio. Si no puede determinar la cerradura, abre Casa. Usa la superficie crema, el icono de cerradura y el texto de Hogar. La ficha aplica las verificaciones habituales al solicitar una apertura.

- [x] En Android emulado, añadir el widget de 2 × 1 desde el selector y pulsarlo para abrir la ficha de una cerradura simulada.
- [x] En la APK firmada, confirmar que «Puerta» declara las categorías Android de Inicio y bloqueo y que su destino abre Hogar mediante un Intent privado.
- [ ] Consultar la [guía de widgets de bloqueo de HONOR](https://developer.honor.com/cn/tg/page/tg2026062617314677) para confirmar los requisitos de registro, disponibilidad regional y forma de integración.
- [ ] En un HONOR con MagicOS 11, comprobar que el selector de debajo del reloj ofrece «Puerta». Tocar el widget con el teléfono bloqueado, abrir la ficha y verificar que elegir «Abrir» solicita biometría y que cancelarla evita el envío de la orden.
- [ ] Con una cerradura física, comprobar el diagnóstico en «Aviso al acercarme» con señal cercana, señal débil, Bluetooth desactivado y el canal de notificaciones bloqueado.
- [ ] Con el móvil bloqueado, alejarse y volver a la puerta. Comprobar la entrega del aviso, la revocación al perder la cercanía y la confirmación biométrica.

## Revisión del flujo de apertura

- [x] Con una cerradura simulada y sin cercanía Bluetooth, la ficha solicita huella. El diálogo identifica la cerradura, explica el gesto y muestra «Abrir» deshabilitado. Tocar el extremo no habilita el botón. Deslizar hasta el final lo habilita sin enviar órdenes. Pulsar «Abrir» envía exactamente una orden.
- [ ] En un HONOR físico, comprobar la entrada por aviso desde la pantalla bloqueada, el caducado al perder la señal y las condiciones de la automatización en Home Assistant.

## Hogar 0.3.65 · Llegada y detección BLE

- [x] Compilaciones debug y release, Android Lint y pruebas unitarias, incluida la validación del contenido del evento de llegada. Firma cotejada con Hogar 0.3.64.
- [ ] Repetir con la APK final las pruebas instrumentadas de llegada, señal fuerte, salida y caducidad. La compilación previa del detector pasó esos casos. El emulador de la APK final no terminó la ejecución.

- [x] En el HONOR físico, actualizar de 0.3.64 a 0.3.65 y verificar que aparece el aviso de Hogar junto a la puerta. En una lectura pasiva de 16 segundos, el móvil detectó 46 anunciantes BLE y ninguno en formato iBeacon. Se retiró el diagnóstico temporal. Al alejarse, el aviso ya no figuraba entre las notificaciones activas. La expiración por distancia aún requiere una medición dentro de la misma ventana BLE.
- [ ] En un HONOR físico con la cerradura calibrada, salir y volver a la zona Casa. Antes de llegar a la puerta no debe haber aviso. Cerca de la cerradura debe aparecer una sola solicitud de huella.
- [ ] Probar una llegada sin aproximarse a la cerradura y esperar tres minutos. Comprobar que la búsqueda termina. Repetir saliendo de la zona durante la ventana.
- [ ] En la traza de Home Assistant, comprobar `arrival_zone`, `ble_nearby` y `biometric_confirmed` al aceptar la huella. Cancelarla debe dejar la cerradura sin accionar.
- [x] En la instalación real de Home Assistant, guardar y recargar «Desbloquear puerta» con una condición que exige el evento de Hogar, la zona de llegada, la cercanía BLE y la huella. Se preservaron la comprobación de cerradura bloqueada y la acción de desbloquear.
- [x] En el editor de plantillas de Home Assistant, comprobar que el evento esperado pasa y que fallan otra zona, BLE ausente, huella ausente, el evento antiguo y la ejecución sin disparador. La prueba no emitió eventos ni accionó la cerradura.
- [ ] Capturar el evento de llegada del HONOR físico en Trazas y confirmar el recorrido de desbloqueo con Hogar, sin depender del localizador de Companion.

## Hogar 0.3.66 · Aviso de luces al salir

El ajuste «Automatizaciones de ubicación» está en Ajustes del móvil. Usa los controles de ajustes de Hogar y abre los ajustes de permisos de Android cuando faltan la ubicación precisa en segundo plano o las notificaciones. Hogar informa a Home Assistant mediante el evento `hogar_zona_casa`, con `zone: zone.home`, `transition: enter` o `transition: leave` y un identificador de la transición. Usa el radio de Casa y no envía coordenadas. La primera lectura al activar la detección establece el estado inicial. La [automatización](luces-al-salir.yaml) conserva la lista de luces visibles encendidas al salir y espera la confirmación del mismo usuario. El aviso desaparece si se vuelve a entrar en Casa.

- [x] Compilar las variantes debug y release, pasar Android Lint y las pruebas unitarias, y cotejar la firma del APK 0.3.66 con la de 0.3.65.
- [x] En Home Assistant real, guardar la automatización y simular una salida con todas las luces visibles apagadas. La traza se detuvo antes de emitir un aviso o apagar luces.
- [ ] En un emulador o un móvil, verificar los eventos de entrada y salida de Casa. Salir de Casa con una luz visible encendida. Confirmar que llega «¿Apagar las luces?» y funciona «Apagar luces».
- [ ] Confirmar que al ignorar el aviso, al volver a Casa o al cambiar de servidor, no se envía la confirmación. Comprobar el flujo de cercanía de la cerradura con la nueva versión.

## Comprobación de evolutivos en Hogar 0.3.66

- [x] Reiniciar Core desde Home Assistant con las integraciones reales. Core volvió a responder en `18127`; Matter quedó «En línea» con dos dispositivos. El panel volvió a mostrar Dreame Vacuum, Ring, Xiaomi Home y Zigbee. Esta prueba usa el reinicio de Core, no el botón de Casa Server.
- [x] Ejecutar nueve pruebas unitarias de Ring, estados del robot y eventos de zona. Las nueve pasaron.
- [x] Revisar las entidades Ring de la instalación real. Home Assistant mostró dos entidades de evento y ninguna entidad de cámara para el interfono de audio.
- [ ] Probar una conversación bidireccional de Ring Intercom Audio con la integración comunitaria en un entorno de prueba antes de modificar la integración de producción.
- [x] Cotejar el paquete paisa con el español oficial. Los catálogos de `r2469a` y `r2469x` devuelven el mismo archivo español. Los 345 clips están presentes, 65 son personalizados y 280 son de fábrica. El clip `107.ogg`, asociado al inicio de secado en la tabla comunitaria, coincide con el original. `106.ogg` y `169.ogg` se han personalizado.
- [ ] Instalar y escuchar el paquete corregido en Tomasa. Home Assistant mostró el robot en la base y el selector `input_select.dreame_voz` sin estado conocido.
- [x] Confirmar que el servicio de widgets del Honor registra el proveedor «Puerta». La comprobación de la posición bajo el reloj queda pendiente con el teléfono desbloqueado.
- [ ] Añadir selección de otras zonas e identificación del móvil. La versión comprobada publica `zone.home`; Home Assistant tiene una zona configurada en esta instalación.

## Hogar 0.3.67 · Refresco de luces

- [x] Compilar debug y release, ejecutar Lint y las pruebas unitarias. Verificar los cambios externos de encendido, desconexión y descarte de eventos de brillo o de otros dominios en el filtro WebSocket. Confirmar firma e instalación de la versión en el Honor.

- [ ] En un móvil, encender y apagar una luz desde Home Assistant. Verificar que la tarjeta en Hogar sigue el estado y que se mantiene visible mientras cambia la red o falla una lectura.
- [ ] Tirar hacia abajo al comienzo de Inicio. Verificar el indicador de carga y comprobar que el gesto horizontal de Habitaciones y el desplazamiento normal siguen funcionando. Repetir con una lista larga.
- [ ] En la ficha de luz, comprobar estado y brillo al cambiar el dispositivo desde Home Assistant y al cerrar la ficha.

## Hogar 0.3.68 · Indicador Material 3 Expressive

- [x] Compilar debug y release, ejecutar Lint y las pruebas, y cotejar la firma del APK.
- [ ] En un móvil, tirar hacia abajo al comienzo de Inicio. Verificar el indicador de formas animadas de Material 3 Expressive, la actualización de la tarjeta al cambiar una luz en Home Assistant y la retirada del indicador al terminar o fallar la consulta.

## Hogar 0.3.69 · Proximidad Bluetooth dentro de Casa

- [ ] Con el Honor bloqueado y dentro de Casa desde hace más de tres minutos, acercarse a la puerta hasta recibir el aviso.
- [ ] Mientras el teléfono siga junto a la puerta, comprobar que el aviso no se repite en cada búsqueda. Alejarse y volver para comprobar que se rearma.
- [ ] Con el aviso activo, comprobar que tocarlo abre el flujo de huella. Cancelar la huella y comprobar que la automatización no se ejecuta. Repetir con una lectura caducada y al salir de Casa.

## Hogar 0.3.70 · Búsquedas BLE al caminar dentro de Casa

- [x] Compilar debug y release, pasar Android Lint y 38 pruebas unitarias. Verificar la firma y actualizar el Honor con la configuración conservada. Android solicita el permiso de actividad física por separado.
- [ ] Actualizar con una cerradura ya calibrada y activar «Actividad física» desde «Aviso al acercarme» sin calibrar de nuevo.
- [ ] Con el Honor bloqueado, caminar dentro de Casa lejos de la puerta, parar, volver a caminar un trayecto largo hasta la puerta y comprobar que el aviso solo aparece junto a la cerradura.
- [ ] Verificar que salir de Casa retira el aviso y desactiva tanto el reconocimiento de actividad de Hogar como la búsqueda BLE. Repetir con el permiso de actividad física revocado.
- [ ] Tocar el aviso, cancelar la huella y comprobar que no se envía el evento de apertura.

## Hogar 0.3.71 · Condición de movimiento y transporte cifrado

- [x] Compilar debug y release, pasar Android Lint y 38 pruebas unitarias. Verificar la firma e instalar en el Honor.
- [x] Verificar que la app rechaza conexiones HTTP de red y que Casa Server conserva el acceso de bucle local en el mismo equipo.
- [x] Guardar y volver a abrir «Desbloquear puerta» en Home Assistant. Verificar en Plantillas que la condición acepta el booleano verdadero y rechaza el campo ausente, falso o textual. No ejecutar la automatización durante la prueba.
- [ ] En el Honor, autorizar «Actividad física» y repetir la prueba con el móvil bloqueado. Confirmar que la traza contiene `walking_detected` y que cancelar la huella no envía el evento.

## Hogar 0.3.72 · Condiciones reutilizables

- [x] Compilar debug y release, pasar Android Lint y la prueba de las plantillas. Verificar la firma e instalar en el Honor.
- [ ] Con Actividad física desactivada, verificar el acceso desde Ajustes y desde un disparador de proximidad. Autorizar el permiso y comprobar que la automatización conserva sus cambios de edición y su calibración.
- [ ] En «Desbloquear puerta», abrir las condiciones existentes de movimiento y de cercanía, cancelar la edición y comprobar que la regla de Home Assistant conserva sus condiciones y acciones.
- [ ] Crear otra automatización con disparador de proximidad de Hogar. Añadir ambas condiciones, editar un nombre, guardar y comprobar en Home Assistant que ambas plantillas están presentes.
- [ ] Añadir, editar y quitar varias condiciones de estado. Confirmar que guardar cambios de nombre o disparador no reescribe condiciones de Home Assistant que no se editaron.

## Hogar 0.3.73 · Ventanas BLE al acercarse a la puerta

- [x] Compilar debug y release, pasar Android Lint y las pruebas de cadencia, cotejar la firma e instalar en el Honor. El permiso de actividad física siguió concedido.
- [x] Con 0.3.72 en el Honor, verificar el permiso de actividad, la recepción de eventos de movimiento y el fallo del aviso durante un recorrido. El historial Bluetooth muestra ventanas que terminaron alrededor de un segundo.
- [x] Repetir el acercamiento con 0.3.73 y el permiso concedido. Android entregó eventos de actividad, pero el recorrido no produjo una búsqueda o un aviso verificable.
- [ ] Al detener el recorrido, comprobar que el escaneo termina y al salir de Casa se retira el aviso. Cancelar la huella y comprobar que la cerradura no se acciona.

## Hogar 0.3.74 · Inicio de marcha

- [x] Compilar debug y release, pasar Android Lint y pruebas, cotejar la firma e instalar en el Honor. Verificar que Android registra el evento de inicio de marcha.
- [ ] En el Honor, verificar que Hogar se suscribe al inicio de marcha solo en Casa y que el evento activa una ventana BLE incluso antes de la siguiente estimación periódica.
- [ ] Con el Honor desbloqueado y, en una aproximación separada, bloqueado, verificar la lectura de la cerradura y la publicación del aviso. Cancelar la huella y confirmar que no se envía el evento de apertura.

## Hogar 0.3.75 · Prueba de la señal calibrada

- [x] Compilar debug y release, pasar Android Lint y las pruebas unitarias, cotejar la firma e instalar en el Honor.
- [ ] En el Honor, abrir Ajustes, Aviso al acercarme y Comprobar señal Bluetooth. Probar cerca de la cerradura y a distancia. Verificar los estados cerca, señal débil y señal ausente sin enviar una orden a Home Assistant ni cambiar la calibración.

## Hogar 0.3.76 · Ajuste del umbral sin cambiar de señal

- [x] Compilar debug y release, pasar Android Lint y las pruebas de separación de lecturas, cotejar la firma e instalar en el Honor.
- [ ] Medir la dirección Bluetooth guardada junto a la puerta y en el punto donde el aviso debe seguir oculto. Guardar el umbral solo si las mediciones se separan. Verificar que se conservan la dirección y la automatización y que se invalida la cercanía anterior.
- [ ] Con el Honor desbloqueado y bloqueado, verificar en recorridos separados que el aviso aparece solo junto a la puerta. Abrir la solicitud de huella, cancelarla y comprobar que la cerradura no se acciona.

## Hogar 0.3.77 · Detector físico de pasos

- [x] Compilar debug y release, pasar Android Lint y las pruebas unitarias, cotejar la firma e instalar en el Honor con el modo desactivado.
- [ ] En un Honor compatible, habilitar «Detector físico de pasos» desde «Aviso al acercarme». Verificar que aparece un indicador silencioso en Casa y que se retira al salir o al desactivar el modo.
- [ ] Con el móvil bloqueado, caminar dentro de Casa. Comprobar que los pasos activan ventanas BLE. Parar y verificar que se termina la ventana. Repetir con el móvil desbloqueado.
- [ ] Conservar el umbral ajustado. Comprobar que llegar a la puerta produce el aviso y que a distancia no aparece. Al tocarlo, comprobar que el diálogo de huella sigue siendo obligatorio y cancelarlo.

## Hogar 0.3.78 · Revalidar la señal después de la huella

- [x] Compilar debug y release, pasar Android Lint y las pruebas de caducidad, y cotejar la firma del APK. Revisar la regla vigente en Home Assistant y sus trazas sin enviar una orden.
- [ ] Desde un aviso de proximidad, completar la huella después de que caduque la lectura original. Con la misma cerradura y dentro de Casa, verificar que una lectura BLE nueva permite que Home Assistant reciba el evento.
- [ ] Repetir saliendo de Casa o alejándose de la señal durante la confirmación. Verificar que la automatización no se ejecuta. Probar también el aviso con el móvil bloqueado y desbloqueado.
- [ ] En «Detector físico de pasos», abrir «Ocultar indicador de pasos» y cambiar solo ese canal. Comprobar que el detector continúa disponible y que el aviso de puerta sigue habilitado.

## Ajustes de Hogar 0.3.79

- [ ] En teléfono, abre «…» y comprueba Ajustes, Editar orden y Automatizaciones. Termina la edición y revisa que el menú vuelva a su estado inicial.
- [ ] En Ajustes comprueba Pantalla de inicio, Dispositivos e integraciones, Avisos y permisos, Conexión y servidor y Ayuda y diagnóstico. En TV se omite Avisos y permisos. En tablet se omiten los avisos exclusivos del teléfono.
- [ ] Entra en Fondo y vuelve dos veces. El foco vuelve primero a Fondo y después a Pantalla de inicio. Comprueba también el retorno desde la configuración de conexión sin guardar cambios.
- [ ] Revisa que Aviso al acercarme aparezca solo con una cerradura vinculada al servidor actual. Comprueba que consultar los permisos no inicia una calibración ni ejecuta una acción.

## Segundo acercamiento a la puerta · Hogar 0.3.81

- [ ] Tras un aviso, dejar caducar la lectura sin recibir muestras débiles. Volver a caminar transcurrido el minuto de espera. Exigir dos lecturas suficientes y un único aviso nuevo. Repetir con pantalla bloqueada y desbloqueada.
- [ ] Verificar que una señal débil, una sola lectura suficiente y una segunda visita dentro del minuto no generan otro aviso. Cancelar la huella y comprobar que la puerta permanece bloqueada.
- [ ] Actualizar dentro de Casa. Si se desconoce la zona, comprobar una lectura de red al abrir Hogar. Rechazar datos caducados, imprecisos o de fuera y respetar las transiciones recibidas mientras se espera. Verificar que la inicialización de la puerta no emite eventos de llegada al servidor.

## Cierre de búsquedas BLE de puerta · Hogar 0.3.82

- [ ] En un teléfono con detector físico, contar búsquedas activas de Hogar antes de caminar y después de parar. Repetir con la pantalla bloqueada, con la pantalla encendida y con un recorrido de más de ocho segundos. Comprobar que no se acumulan búsquedas.
- [ ] Confirmar que salir de Casa o parar el servicio cancela la búsqueda original y descarta las respuestas tardías. Verificar que se conserva la señal, el umbral y la huella.

Evidencia en Honor 0.3.82. Tras actualizar, 54 búsquedas iniciadas y 54 cerradas. El primer ciclo posterior duró 3984 ms, recibió tres resultados y dejó 55 iniciadas y 55 cerradas. Pruebas de sesión, sustitución y pérdida de permiso superadas. La entrega del aviso al cruzar el umbral requiere una prueba física independiente.

## Animaciones · Hogar 0.3.83

[Inventario y pruebas](design/animaciones-0383.md)

- [x] Abrir y cerrar Habitaciones con y sin animadores en móvil emulado. Volver de segundo plano después de refrescar y comparar la cuadrícula.
- [x] Abrir luz, cerradura, hervidor, robot, opciones, mapa, programación y editor de automatizaciones con datos simulados.
- [ ] Interrumpir desplazamiento de categorías y apertura de Habitaciones en hardware. Verificar bordes y foco en TV y letra grande en móvil.
- [ ] Alternar redes durante el refresco y cambiar de mapa con una petición en curso. Comprobar el resultado con servidor real.

## Casa Server 0.2.17 · Recuperación durante el arranque

- [x] Probar StartupChecksTest en Java 11. Comprobar recuperación tras error de E/S y resultado negativo, límite de cuatro intentos, comprobación puntual sin reintentos, cancelación durante la espera y rechazo inmediato de un error de seguridad.
- [x] Comparar el certificado y los 22 archivos de assets y lib con la actualización oficial 0.2.16. Se conserva el formato de actualización para instalaciones ya preparadas.
- [ ] Reiniciar un Streamer con arranque automático y red local activados. Confirmar que arranca sin abrir la aplicación y comprobar el puerto configurado, la disponibilidad de Matter y el túnel.
- [ ] Repetir con DHCP lento. Examinar los eventos waiting_for_lan, lan_policy_timeout, startup_retry y startup_check_failed. Sin dirección privada tras 30 segundos, comprobar acceso por bucle local. Si la red llega después de aplicar la configuración, puede requerirse reiniciar el servicio para recuperar el acceso LAN.
- [ ] Detener manualmente durante la espera y comprobar que el servicio no reaparece hasta el siguiente inicio autorizado.

## Hogar 0.3.84 · Llamadas de Ring Intercom Audio

- [x] Instalar la variante opcional en el Streamer. Comprobar HTTP 200 de Core y negociación WebSocket 101 de Matter. Verificar en Estados la relación entre el canal de audio y el evento de timbre de Ring.
- [x] En emulador Android API 37 y con Home Assistant simulado por HTTPS, recibir el aviso con pantalla apagada y verlo en el bloqueo. Tocar el aviso abre los controles sin iniciar el micrófono. Comprobar audio WebRTC de prueba en ambos sentidos, silencio y colgado. Sin huella registrada la apertura queda bloqueada.
- [x] Probar cambios de estado parciales, duplicados, eventos caducados, puertas distintas, controles ocultos y audio no disponible. Pasaron 52 pruebas unitarias y lint.
- [ ] En Honor físico, verificar permisos, entrega en reposo prolongado, conversación con el portal real, salida de sonido, cancelar huella y autenticar con el propietario presente. Verificar con Wi‑Fi y datos móviles.

## Hogar 0.3.85 · Mejorar voz

Referencia de llamada 0.3.84. Emulador de teléfono API 37, 1080 × 2400, inglés, panel claro, servidor HTTPS de prueba con WebRTC y voz sintética.

- [x] Comprobar «Mejorar voz» activo en la primera llamada, desactivar, colgar, volver a llamar y confirmar que sigue desactivado. Reactivar sin cortar el audio.
- [x] Inyectar voz con tonos de 100 y 150 Hz. En doce mediciones con ambas bandas activas la atenuación mediana fue de 21 y 19 dB respectivamente. Al retirar los tonos se liberaron las dos bandas. La llamada mantuvo tráfico de audio en ambos sentidos.
- [x] Ejecutar pruebas del detector a 44,1, 48 y 96 kHz con tonos persistentes, transitorios y espectro ancho.
- [ ] Comparar la inteligibilidad con el interfono real en el Honor, auricular y altavoz. Revisar texto ampliado y el estado de recuperación ante fallo del motor de audio.

## Hogar 0.3.86 · Detección automática del zumbido de Ring

- [x] Probar frecuencias fuera de la rejilla FFT a 44,1, 48 y 96 kHz, dos picos próximos, una vocal sintética con y sin fundamental, tono móvil, transitorios y fallo del motor. Pasaron cinco pruebas de JavaScript.
- [x] Llamada WebRTC en emulador Android API 37 con voz sintética y tonos de 137,4 y 923,7 Hz. En 12 lecturas con ambos filtros activos, las frecuencias estimadas medianas fueron 137,68 y 923,55 Hz y las atenuaciones medianas en los puntos espectrales correspondientes fueron 16,5 y 15,5 dB. Al retirar ambos tonos, la voz continuó sin filtros selectivos activos.
- [ ] Comparar el resultado con y sin mejora en el portero físico. Revisar la inteligibilidad de voces graves, vocales largas y sonidos coincidentes con el ruido.

## Hogar 0.3.87 · Configuración de audio del interfono

- [x] En emulador Android API 37, 1080 × 2400, inglés y panel claro, abrir el ajuste con un servidor HTTPS simulado y el permiso RECORD_AUDIO denegado. La oferta WebRTC fue de solo recepción. Los tonos de 137,4 y 923,7 Hz aparecieron como 137,4 y 923,6 Hz.
- [x] Pulsar Intensa, alternar entre original y filtrado, guardar y reiniciar el proceso. Se recuperaron la intensidad y ambos valores. Repetir con habla sin zumbido y comprobar que conserva los valores anteriores.
- [x] Ejecutar lint, 52 pruebas unitarias Android y 8 de JavaScript. La prueba de nivel comprueba los tres ajustes de reducción sobre un tono almacenado.
- [ ] En Honor físico recorrer desde la tarjeta, comprobar texto ampliado y contraste, y comparar con el portero real en silencio y durante una conversación. La prueba de emulador abrió directamente Ajustar audio.

## Hogar 0.3.88 · Muestra del portero

- [x] Emulador Android en inglés con Ring simulado por HTTPS y micrófono denegado. Verificar oferta de solo recepción y cierre tras cinco segundos. Probar los controles de reproducción y eliminación. El emulador tenía la salida de sonido desactivada.
- [x] Guardar en Descargas y analizar el WAV de 240 000 muestras, mono, 48 kHz y 16 bits. La primera prueba produjo silencio. Tras conectar el elemento multimedia se conservaron los tonos de 137,4 y 923,7 Hz. La captura rechaza PCM completamente nulo.
- [x] Pasar calidad Android y nueve pruebas JS. Retirar servidor y componentes simulados de la compilación final.
- [ ] Escuchar el WAV en el Honor y analizar el zumbido del interfono real.

## Hogar 0.3.89 · Zumbido eléctrico

- [x] Diez pruebas JS con armónicos débiles de 50 y 60 Hz, interrupción, liberación, protección de vocales y grabación.
- [x] Reproducir localmente los espectros de una muestra de cinco segundos. Con seis bandas se detectaron los tonos dominantes en las primeras cinco ventanas. La grabación y los espectros quedan fuera del repositorio.
- [ ] Validar en llamada real en el Honor, alternar Mejorar voz y comprobar la inteligibilidad del habla.

## Hogar 0.3.90 · Interfono

- [x] Probar en emulador con servidor HTTPS simulado la llamada bidireccional, los controles compactos, la ausencia de apertura sin biometría y el despliegue de Diagnóstico de audio. Cerrar el emulador.
- [x] Calidad Android y 11 pruebas JS. Simulación local de las bandas y ganancia con la muestra de cinco segundos, sin adjuntar datos al repositorio. La reducción estimada de fondo con las bandas en modo normal pasa de 2,46 a 5,94 dB al añadir la ganancia de pausas intensa.
- [ ] Verificar en Honor la huella y cancelación en llamada y acción rápida. Comparar habla suave y ruido durante una conversación real.

## Hogar 0.3.91 · Filtro por bandas

- [x] Probar WebRTC en el emulador Android con un servidor local simulado y audio sintético en ambos sentidos. Confirmar que el procesador recibe bloques al contestar y al reactivar Mejorar voz. Colgar y cerrar el emulador.
- [x] Ejecutar 13 pruebas JS, incluidas reconstrucción de impulso, silencio, cambio de intensidad y limitación independiente de graves.
- [x] Procesar localmente la mezcla de cinco segundos de voz simulada y ruido real en Chromium con Web Audio. En Intensa, variación RMS de −24,5 dB en la pausa final, −10,8 dB en el tramo del impacto y −2,5 dB en la frase posterior. Sin archivos de audio en el repositorio.
- [ ] Comprobar latencia, consonantes y voces bajas durante una conversación real en el Honor.

## Hogar 0.3.92 · Puertas y llamadas

- [x] Android emulado y Home Assistant HTTPS simulado. Verificar ficha detallada por pulsación larga, gesto reforzado con ubicación desconocida, rechazo de huella incorrecta sin orden y una sola orden tras huella válida en cada puerta.
- [x] Probar recepción con pantalla apagada, Contestar, Rechazar, Colgar y alternativa con dos acciones al denegar pantalla completa. Confirmar que Escuchar empieza con micrófono silenciado y que Hablar pasa a conversación WebRTC.
- [x] Probar el margen de ubicación, coordenadas inválidas y antigüedad de lectura en DoorCheckTest.
- [ ] Honor físico. Medir precisión dentro y fuera de Casa, comprobar el tono con la pantalla bloqueada, el ahorro de batería y una llamada del Ring real.
- [x] Con bloqueo y PIN configurados en el emulador, el timbre abrió la actividad y la notificación de llamada desapareció al agotar el tiempo. El emulador sin audio permite comprobar la solicitud de sonido, pero queda pendiente escuchar el tono en el teléfono.

## Hogar 0.3.93 · Alta y entidades Demo

- **Pasa** · Home Assistant Core 2026.12.2 con Demo en una instancia desechable y móvil Android API 37. [Inventario y pruebas](pruebas/hogar-demo/README.md). La cuadrícula separa las lecturas CO/CO₂ y mantiene las acciones de cada tarjeta dentro de sus márgenes.
- **Pasa** · Encender y apagar el ventilador, comprobar niveles de velocidad y consultar su porcentaje en el servidor. Abrir la cortina parcialmente, cambiar posición y comprobar su valor final. Pausar y reanudar audio, cambiar volumen y humedad objetivo. Las fichas de estado no ofrecen controles de apertura en válvulas ni accesos genéricos.
- **Pasa** · Robot simulado en pausa, reanudar la misma tarea mediante vacuum.start. Retorno al origen revisado en emulador de móvil.
- **Pasa** · Pruebas automáticas de archivo incompleto, alterado, sobredimensionado y correcto. SHA-256, firma y tamaño del instalador completo verificados. Respuesta pública parcial HTTP 206 de GitHub.
- **Bloqueado** · Instalación completa sobre un Google TV Streamer limpio, emparejamiento local y navegación con mando en este ciclo. El emulador solo tiene ABI arm64-v8a. No borrar un servidor en uso para probar el alta. No se verificaron cámaras ni audio físico en Demo.
- **Pasa** · APK firmado en emulador API 37. Bienvenida → servidor existente → búsqueda → dirección manual. Bienvenida → instalar → instrucciones en móvil incompatible y acceso a la guía. Acerca de muestra 0.3.93 y el enlace de privacidad. [Capturas](instalar-casa-server.md).
- **Pasa** · Ficha compacta con icono y estado en línea. Sin barra en el ventilador sin porcentaje, con barra en el regulable. Consigna de bomba de calor confirmada a 19 °C. 59 pruebas unitarias, Android Lint sin incidencias y certificado de firma idéntico al de 0.3.92.

## Hogar 0.3.94 · Transiciones y diagnóstico

- **Pasa** · Android API 37 en emulador con servidor simulado. Abrir y volver desde ventilador, luz, enchufe, cerradura, interfono, humo, hervidor y robot. Revisar a velocidad normal y repetir ventilador y robot a velocidad reducida. En los fotogramas capturados no se ven miniaturas ni destellos del panel entre superficies. La grabación no cubre todos los fotogramas del compositor.
- **Pasa** · Con animaciones desactivadas, abrir el detector de humo y volver inmediatamente al panel. Con animaciones activas, pulsar Atrás durante la apertura del ventilador y verificar que no queda una capa superpuesta.
- **Pasa** · En la variante de laboratorio, activar el registro local y escribir un evento. Desactivarlo, comprobar que el archivo desaparece y que otro evento no lo vuelve a crear. Reactivar el registro. No se envían informes.
- **Bloqueado** · Sin prueba física de fluidez en Honor ni con mando en Streamer en esta revisión. Verificar los dos formatos en hardware, incluido el retorno si la entidad ya no se ve.

## Hogar 0.3.95 y Casa Server 0.2.20 · Avisos

- **Pasa** · Home Assistant Core 2026.12.2 en contenedor ARM64 aislado, ntfy 2.38.4 y socket Unix privado. El servicio casa_ntfy.send entrega al usuario seleccionado, excluye a la segunda cuenta y respeta la cancelación de suscripción. El transporte de FCM simulado verifica el aislamiento y la caducidad de referencias. Prueba en runtime/shroot-probe/kirkwood/tests/push_integration.py, con el componente en /config/custom_components, CASA_NTFY=1 y el broker escuchando en /casa-alerts/bus.sock.
- **Pasa** · Emulador Android API 37 y servidor HTTPS simulado. Oferta inicial al conectar, selección ntfy, recepción del aviso de prueba en home_alerts y canal de conexión ntfy_connection independiente. El mismo APK de laboratorio inicializó dos proyectos Firebase de prueba en procesos separados sin recompilar.
- **Pasa** · 59 pruebas unitarias, lint, compilación de lanzamiento y comparación de los certificados de Hogar y Casa Server con sus versiones anteriores.
- **Bloqueado** · Falta prueba final en el Streamer y el Honor, incluido arranque de Shroot, registro del móvil con Google, entrega con pantalla bloqueada, selector de documentos y consumo. La entrega de FCM requiere un proyecto real. Sentry se distribuye sin destino y sin envío.

## Hogar 0.3.96 y Casa Server 0.2.21 · Ring

- **Pasa** · Home Assistant Core 2026.12.2 y ntfy real en contenedor ARM64 aislado, con cuenta y entidad de prueba. Verificar vinculación, eventos antiguos, movimiento, timbrazo, duplicado, aislamiento entre cuentas y desvinculación.
- **Pasa** · Android API 37 en emulador con Home Assistant simulado por HTTPS. Antes de la prueba se observa RingWatch. Al confirmar la referencia por ntfy solo queda HomePush. Con pantalla apagada, dos envíos del mismo timbrazo producen un único aviso de llamada con Contestar y Rechazar. Rechazar lo cierra.
- **Bloqueado** · Falta timbre físico, comprobación del audio en una llamada real, entrega por Google y batería del Honor. No se realizó ninguna apertura de puerta.

### Hogar 0.3.97 · Aviso al acercarme

La ficha de permisos conserva los controles de calibración, prueba y desactivación. DoorProximitySetup reutiliza el texto de estado para indicar pausa y tiempos locales en español e inglés.

| Criterio observable | Prueba | Resultado | Evidencia |
| --- | --- | --- | --- |
| Visitas seguidas | Alejarse y regresar en menos de un minuto sin avisos duplicados durante una visita | Pasa en JVM | DoorApproachTest y DoorRulesTest |
| Continuidad | Mantener una búsqueda si mejora la señal y hay marcha, con una única ampliación limitada | Pasa en JVM | DoorRulesTest, DoorWalkWindowTest |
| Asociación | Distinguir disparadores activos de otra cerradura, de una etiqueta o deshabilitados | Pasa en JVM | DoorRulesTest |
| Android y servidor real | Pantalla bloqueada y desbloqueada, medir latencia, cancelar huella, comprobar pausa tras borrar en servidor y revisar texto con fuente ampliada | Bloqueado | Sin Honor ni sesión de Home Assistant accesible. Las simulaciones de reglas no validan la radio ni la interfaz física. |

### Hogar 0.3.98 · Emparejamiento y diagnóstico

Referencia de diseño en fichas-hogar. En el menú + los tres protocolos conservan el mismo nivel y un divisor separa Crear grupo de luces. DevicePairing usa la acción principal azul de NordicPanel para dar de alta, abrir la ventana o actualizar la búsqueda. Compartir y escanear son alternativas. La navegación atrás conserva el estilo propio. Detalles en [diagnóstico de Hogar](diagnostico-hogar.md).

| Criterio observable | Prueba | Resultado | Evidencia |
| --- | --- | --- | --- |
| Jerarquía y navegación | Emulador Android API 37, 1080 × 2400, inglés | Pasa | Inspección de +, ambas rutas Matter, botón principal de Zigbee y navegación atrás |
| Panel y segundo protocolo durante espera | Servidor HTTPS simulado, Matter demorado 45 segundos | Pasa | Nueva suscripción y consulta de registros. Zigbee se abrió 11 segundos después del inicio de Matter, antes de su respuesta |
| Fallo del asistente | Emulador, Google Play sin conexión a la API de alta | Pasa | Estado 17 y mensaje de error conservando la alternativa de compartir |
| Alta física Thread | Honor, router de borde y bombilla nueva | Bloqueado | Sin móvil conectado. El emulador no pudo iniciar el asistente. Las pruebas del comando y del menú no verifican esta fase |
| Tablet, TV, tema alternativo y fuente ampliada | Revisión visual física | Bloqueado | Sin dispositivos conectados |

### Hogar 0.3.99 · Registro de altas y Automatizaciones

Referencia de diseño en fichas-hogar y flujo de automatizaciones de Home Assistant. El menú + da acceso al registro completo. PairingResults emplea las filas de dispositivos existentes y distingue entre permiso de unión, alta encontrada, fin sin altas y registro no disponible. El editor usa el fondo y controles de Hogar con una lista vertical, buscador, interruptor y menú. El nombre abre la edición cuando hay configuración disponible, mientras que la ejecución manual requiere confirmación desde las opciones. El formulario agrupa disparadores, condiciones opcionales y acciones. Los botones de añadir usan el mismo estilo.

| Caso | Entorno y evidencia | Resultado |
| --- | --- | --- |
| Dos equipos sin entidades en Inicio | Android API 37, 1080 × 2400, inglés, HTTPS simulado. Aparecieron en Zigbee con nombre, fabricante y modelo. El registro previo no se marcó como nuevo | Pasa |
| Identificador anterior, nombre cambiado, dispositivo sin nombre y fallo de lectura inicial | Pruebas JVM de PairingResults | Pasa |
| Interruptor, búsqueda y edición | En el emulador se activó una regla simulada, se filtró por nombre y se abrió su formulario tocando el resultado. Revisión visual de lista y formulario | Pasa |
| Pulsador real, Zigbee2MQTT, Bluetooth, alta física Matter, tablet y mando | Sin prueba física en esta sesión. Las pruebas de comparación de registro cubren la lógica compartida, sin validar esos transportes | Bloqueado |

### Hogar 0.3.100 · Movimiento y automatizaciones

Referencia en fichas-hogar y capturas del panel de Habitaciones y el editor. Cambios de presentación sin modificar las reglas del servidor. Emulador API 37, 1080 × 2400, inglés, HTTPS simulado.

| Caso | Evidencia | Resultado |
| --- | --- | --- |
| Abrir y volver desde lámpara y hervidor | Grabaciones antes y después con animación a escala 3. La luminosidad media mínima de la franja lateral pasó de 54 sobre 72 iniciales a 73 sobre 73. Revisión visual del contorno | Pasa |
| Desplazar categorías y abrir Habitaciones | Reproducido el fragmento junto a Sensores. Tras el cambio se ve la primera pastilla completa sin el fragmento | Pasa |
| Automatizaciones | Cuatro reglas sin búsqueda, 22 con búsqueda, filtro de una coincidencia. Verificadas filas incompletas, alta nueva y pasos de aviso de luces simulados | Pasa |
| Mando, móvil físico, RTL y llamadas reales | Sin prueba en este ciclo | Pendiente |

### Hogar 0.3.101 · Avisos directos

Referencia en avisos-hogar. Selección dentro de Avisos y permisos. Se conservan el proveedor anterior y los controles para cambiar o desactivar. Sin cambios en automatizaciones instaladas.

| Caso | Entorno y evidencia | Resultado |
| --- | --- | --- |
| Alta y reconexión | Android API 37 y Core 2026.12.2 aislado con puente local de pruebas TLS y sesión de laboratorio. Registro 201, suscripción, confirmación aceptada, nueva entrega tras cortar el transporte y al repetir el registro | Pasa |
| Condición y respuesta | Dos reglas de laboratorio. Con condición falsa no hubo ejecución, con verdadera llegó al segundo plano. Pulsación en Android, evento HTTP 200 y segunda regla ejecutada. También se confirmó otro aviso con pantalla apagada | Pasa |
| Desactivar | Indicador de avisos desactivados y servicio HomePush detenido | Pasa |
| Retirar ntfy | Faltan teléfono físico, Firebase real, llamadas de Ring y revisión individual de reglas de la instalación. El componente sigue dando servicio a Firebase | Pendiente |

### Hogar 0.3.102 y Casa Server 0.2.22 · Prioridad y respuestas

| Caso | Entorno y evidencia | Resultado |
| --- | --- | --- |
| Avisos con bloqueo seguro | Android emulado API 37 con PIN. Cinco niveles por canal, 15 combinaciones comprobadas en NotificationManager. Android asigna importancia alta a 4 y 5 | Pasa |
| Respuestas | Se reprodujo una pérdida de respuesta al terminar de desbloquear. Tras corregirla, un botón por canal activó la automatización de respuesta en Core 2026.12.2 una vez desbloqueado. El receptor de prueba creó una notificación persistente para evitar depender del proveedor elegido | Pasa |
| Transporte | Core en laboratorio, WebSocket de mobile_app y ntfy 2.38.4 ARM64 real con puente de pruebas. Para Firebase se simuló la entrega de la referencia hasta el receptor, con consulta HTTPS al componente y comprobación de la prioridad enviada al puente | Parcial |
| Distribución | 72 pruebas unitarias, Android Lint y firmas anteriores verificadas. Sin despliegue en el Streamer o el Honor, ni credenciales de Firebase de producción | Parcial |

## Consentimiento · Hogar 0.3.103 y Casa Server 0.2.23

Referencia de diseño en las fichas de Hogar. La decisión opcional aparece al abrir normalmente una compilación configurada. Compartir usa el color principal y Ahora no mantiene el mismo tamaño. La política se puede consultar sin aceptar. El registro local y la exportación son independientes. En Privacidad se cambia la elección sin conectar una vivienda.

- [x] Emulador Android API 37 en español e inglés, APK debug del cliente y APK de interfaz del servidor sin motor nativo. Verificar los dos botones, la política y ausencia de consentimiento inicial con un destino local ficticio.
- [x] Rechazar en Hogar, aceptar en Casa Server y comprobar la persistencia tras reiniciar. En español, salir con Atrás en Casa Server y aceptar en Hogar. Verificar que cambiar la decisión en Privacidad se conserva en ambos paquetes.
- [x] Hogar sin destino, verificar ausencia del archivo de configuración en la APK, pruebas unitarias y Lint.
- [ ] Antes de distribuir con Sentry, verificar proyecto real, región UE, 30 días de retención, descarte de IP, acuerdo de tratamiento, acceso a las políticas publicadas y recepción de un error de prueba solo tras aceptar. Probar también en TV con mando y el servidor completo.

## TV · Clean Your TV 3.6.4 y Hogar 0.3.103

Acceso rápido con sensores opcionales por perfil local, sin cambiar el panel completo. Usar las acciones compactas del panel y el botón principal Guardar. Cerrar descarta cambios. Si faltan lecturas se informa en el selector. El acceso del servidor prueba primero el paquete actual y conserva la alternativa antigua.

- [x] Google TV Streamer con Casa Server 0.2.22, en español. Instalación sobre Clean Your TV 3.6 y Hogar 0.3.49 sin desinstalar. Abrir Inicio desde el botón, seleccionar un sensor de siete, guardar con mando virtual, volver y abrir otra vez. Verificar el foco al regresar y quitar la selección temporal.
- [x] Reiniciar el servicio con Inicio visible y sin pulsar Reintentar. Observar fallo de conexión, recuperación del mismo proceso de Hogar, retorno de las siete lecturas tras completar Core y respuesta HTTP 200 y WebSocket 101 de Matter en reposo.
- [x] Abrir Casa Server desde Ajustes del lanzador con OK. Verificar que abre LabActivity. Mantener el launcher predeterminado del sistema.
- [x] Pruebas JVM del launcher (338) y del cliente (72), Lint del cliente sin incidencias.
- [ ] Distinguir la inicialización de integraciones del caso sin sensores. Durante el arranque el selector abierto antes de completar la carga puede aparecer vacío.

## Hogar 0.4.5 · Favoritos por secciones y tarjetas de luz

- [ ] Abre el panel rápido desde Clean Your TV. Solo aparecen las secciones con favoritos: Sensores, Dispositivos, Escenas y Automatizaciones. Debajo queda únicamente **Abrir Hogar**. Sin ningún favorito se muestra el aviso para añadirlos.
- [ ] Marca una escena y una automatización en Ajustes → **Escenas y automatizaciones favoritas**. Aparecen como tarjetas en su sección, piden confirmación y se ejecutan. Al quitarlas, la sección desaparece. **Panel y avisos de TV** y **Sensores de Inicio** siguen accesibles desde Ajustes.
- [ ] Con una IKEA KAJPLATS WS por Matter que anuncia `color_temp` y `xy`, la ficha muestra brillo, tono de blanco y los preajustes Cálida, Neutra y Fría, sin Color ni Efecto. Repite en el panel rápido de TV con el mando: izquierda y derecha mueven cada deslizador.
- [ ] En **Tipo de luz**, elige Color y blancos y luego Automático. La ficha añade y quita Color al momento y la elección se conserva al reabrirla.
- [ ] Con una bombilla RGB, **Color** abre la franja de tono y ocho colores. Al aplicar, Home Assistant recibe `hs_color` y el brillo no cambia.
- [ ] Con la luz apagada, mover el brillo o el tono la enciende con ese valor. Un fallo de red restaura el último valor confirmado.
- [ ] Un enchufe y una luz solo encendido/apagado muestran únicamente Encender o Apagar.

## Hogar 0.4.6 · Deslizadores de luz sin parpadeos

- [ ] Arrastra el brillo y el tono de blanco de lado a lado y suelta. La bombilla cambia una sola vez, sin parpadeos, y el deslizador no vuelve atrás mientras Home Assistant confirma.
- [ ] En TV, pulsa varias veces derecha sobre un deslizador. Se envía un único cambio tras la pausa y el foco no salta a otro botón.
- [ ] Brillo y Tono de blanco van en bloques separados del mismo tamaño: icono, deslizador fino con tirador azul marino y valor (porcentaje o Cálida/Neutra/Fría). La pista del tono muestra el degradado de cálido a frío. No aparecen títulos, kelvin, preajustes ni «Tipo de luz».

## Hogar 0.4.7 · Estado de la luz al encender y barras más largas

- Al encender o apagar una luz Matter/Thread que tarda en informar, la tarjeta ya no muestra «Solicitud enviada a Home Assistant». Vuelve a leer el estado cada segundo (hasta 8 veces) y lo actualiza en cuanto llega, sin tener que pulsar de nuevo.
- La relectura periódica de la tarjeta ya no depende de que la ventana tenga el foco.
- Las barras de brillo y tono llegan más a la derecha: el relleno lateral es solo el radio del tirador y el valor ocupa 48 dp en los dos bloques.

## Hogar 0.4.8 · Barras de la luz apagada

- Con la luz apagada, las barras de brillo y tono muestran, atenuadas, los últimos valores que Home Assistant dio mientras estaba encendida (se recuerdan mientras la app sigue abierta). Antes saltaban al centro con «—».
- Siguen pudiéndose mover: al hacerlo, la luz se enciende con ese valor.

## Hogar 0.4.9 · Robot, luz de solo brillo y animaciones

- Luz: la barra de brillo va de tenue a intensa en la propia barra (como el tono de cálida a fría).
- Luz: los botones de color y efecto, una vez visibles, ya no desaparecen al apagar; se atenúan. La tarjeta no cambia de tamaño.
- Animaciones: las barras se deslizan al nuevo valor, el estado y el atenuado cambian con un fundido corto, y en los mosaicos solo cambia con fundido el texto que cambió; el fondo de encendido/apagado se funde.
- Robot: indicadores discretos (icono pequeño y punto de semáforo verde/ámbar/rojo; la batería muestra su %). Al tocar uno se ve el detalle.
- Robot: barra de progreso con m² y minutos mientras limpia, solo si la integración lo informa (cleaning_progress, cleaned_area, cleaning_time).
- Robot (móvil): orden mapa, zona de limpieza, opciones (con resumen de lo elegido), Iniciar/Pausar y una sola fila Programar · A la base · Localizar. El botón Mapa solo aparece si no hay vista previa del mapa.
- Interfono y demás tarjetas: mantener pulsado ya no abre varias tarjetas seguidas (se ignora una segunda apertura del mismo dispositivo en 1,2 s).
- Actualizaciones: con una cuenta administradora aparece el puntito en ⋯ y «Actualizaciones» en Ajustes; con una cuenta no administradora no aparece nada.

## Hogar 0.4.10 · Actualizaciones solo de integraciones

- Con una cerradura o bombilla Matter cuyo firmware está «en curso» sin versión nueva, la pantalla Actualizaciones no la muestra ni dice «Instalando…».
- Solo aparecen integraciones con versión nueva (por ejemplo HACS). El número del puntito coincide con las filas. Al pulsar «Actualizar» aparece «Instalando…» y desaparece al terminar.

## Hogar 0.4.11 · Opciones del robot en una línea e interfono

- Robot: el botón de opciones dice «Opciones» seguido del resumen, en una sola línea y cortado con «…» si no cabe. En la fila de herramientas del móvil, «Localizar» en vez de «Localizar robot».
- Interfono: mantener pulsado su mosaico muestra el menú del mosaico (renombrar, favorito…) y ya no abre la pantalla de llamada «Conectando».

## Hogar 0.4.13 · Interfono al mantener pulsado

- Mantener pulsado el interfono abre una sola vez su tarjeta de opciones (actividad, abrir app Ring, acción rápida). No abre la llamada «Conectando» ni el menú genérico del mosaico.
- La tarjeta del interfono (móvil, sin cámara) incluye «Mejorar voz · Sí/No», el mismo ajuste que en Ajustes del interfono.
- En modo edición, la barra inferior es compacta: texto de ayuda y botón dorado «✓ Listo» que se distingue del resto (sustituye a «Terminar edición»).
- Categorías propias: en modo edición, «＋ Nueva» crea una categoría con nombre y dispositivos; tocar una categoría propia permite renombrarla, cambiar sus dispositivos o eliminarla (doble toque). Las categorías de serie se editan/ocultan desde su editor.
- Ajustes › «Permisos del móvil»: muestra pasos, ubicación y notificaciones con su estado y abre el permiso del sistema; los disparadores de automatizaciones piden el permiso que falta.

## Casa Server 0.2.26 · Auditoría: copia manual, reintentos limitados y firma

- Copia de seguridad: en Casa Server, **Copia de seguridad › Exportar copia** detiene el servidor, guarda un `.tar.gz` con la configuración de Home Assistant y `matter-lab-data` (sin `config/backups`) y vuelve a arrancarlo si estaba en marcha. **Restaurar copia** lo comprueba antes de tocar nada, deja las carpetas anteriores como `*.before-restore` e inicia el servidor. Probar: exportar, cambiar algo en HA, restaurar y ver que vuelve el estado de la copia y que un dispositivo Matter responde sin volver a emparejarlo. Con un archivo cualquiera, Restaurar dice que no es una copia válida y no cambia nada.
- Reintentos limitados: Core, Matter, el túnel y ntfy prueban 10 veces seguidas con espera creciente (unos 13 a 20 minutos) y después se paran y lo anotan (`*_retries_exhausted` en el diagnóstico). Un arranque que falla antes de Core se repite 3 veces como máximo. Probar: reiniciar el Streamer con el router apagado y encenderlo a los 3 minutos: vuelven HA, Matter y el túnel (`connector_registered`) sin tocar nada.
- Reinicio sin solapes: reiniciar desde Casa Server 10 veces seguidas y comprobar con `ps` que nunca hay dos Home Assistant ni dos Matter a la vez.
- Registros: `lab.log` y `lab-matter.log` no pasan de 8 MB (se guarda el final en `*.previous`).
- Avisos: un aviso con foto, enlace y cuatro botones con `uri` llega por `channel: ntfy` (límite de ntfy subido a 32 KB).
- Publicación: compilar con `HOMERUNTIME_RELEASE_*`, `CASA_RELEASE_CERT_SHA256=<huella de producción>` y `CASA_PREVIOUS_APK=<APK de la versión anterior>`. El script falla si la APK es depurable, si no está firmada con ese certificado o si le falta alguna pieza que tenía la anterior (por ejemplo `assets/cloudflared`). Guarda junto a la APK `*.inputs.sha256` con la huella de cada pieza.

## Casa Server 0.2.27 · Arranque con los avisos activados

- Con **Avisos** activados en Casa Server, el servidor arranca: `starting_core` no va seguido de `error=NoSuchMethodError`, Home Assistant responde y Matter queda «disponible» sin `matter_process_exit=143` cada minuto.
- Si la instalación de los avisos falla, el diagnóstico anota `ntfy install_error=…` y Home Assistant y Matter arrancan igual.
- Copia de seguridad: exportar y restaurar siguen funcionando (las cabeceras tar ya no usan `String.repeat`).
- Firebase: elegir de nuevo el JSON de Firebase en Casa Server sigue funcionando.
- `build-fixture.sh` falla (código 7) si el código vuelve a usar `Files.readString`, `writeString`, `readNBytes`, `transferTo` o `repeat`, que faltan en el Android del Streamer.

## Casa Server 0.2.28 y Hogar 0.4.16 · Alarma con Alarmo

- Casa Server lleva Alarmo 1.10.20 (`runtime/shroot-probe/kirkwood/alarmo`, Apache 2.0) y lo copia a `custom_components/alarmo` al arrancar, con la marca `.managed-by-casa`. Una copia instalada a mano (sin marca) no se toca. Probar: instalar la APK, comprobar que aparece la carpeta y que una segunda arrancada no la reescribe; con otra versión en `manifest.json`, se sustituye entera.
- Hogar › Integraciones › **Alarma**: la primera vez añade Alarmo (sin YAML) y abre sus ajustes. Con un servidor sin Alarmo dice que hay que actualizar Casa Server.
- Ficha de la alarma (móvil, tablet y TV): estado con el modo («Activada · Fuera»), modos que estén activados en Alarmo, teclado solo si hace falta código (también con los números del mando o teclado), cuenta atrás al salir y al entrar, botón rojo para desactivar cuando se dispara. Código incorrecto avisa «Código incorrecto» sin cambiar nada.
- Con una puerta o ventana abierta, «Activar» o el final del tiempo de salida muestran «No se pudo activar · Sin cerrar: …» con **Volver a probar** y **Activar igualmente** (fuerza Alarmo dejando fuera ese sensor).
- Ajustes de la alarma (desde la ficha, no desde Ajustes de la app): modos con tiempo de salida, de entrada y de sonido; sensores con interruptor y modos en los que vigilan (los de humo y agua quedan siempre activos); personas con código y permisos; pedir código para activar/desactivar (solo si ya hay alguien con código); avisos push «Si se dispara» y «Si no se puede activar» por `casa_ntfy.send` al usuario de Hogar. Todo se ve igual en el panel web de Alarmo.
- Probado en la nube (20-12-2026) contra Home Assistant 2026.2 con Alarmo 1.10.20: alta por config flow, activar con retardo, código bueno y malo, fallo por sensor abierto, forzar, disparo con aviso, guardar modo, sensor y aviso. Sin probar aún en un móvil ni en la TV reales.

## Hogar 0.4.17 · Tarjetas sin parpadeo

- Encender o apagar una luz o un enchufe (o activar la alarma) cambia el color de su tarjeta con una transición suave: la tarjeta no desaparece ni se ve transparente ni un instante, en móvil, tablet y TV.
- Con la TV, el foco sobre una tarjeta encendida sigue viéndose con su color de foco.
- Reiniciar Casa Server (o Home Assistant) con Hogar abierto: las tarjetas no desaparecen; pasan a «No disponible» mientras el servidor no responde o arranca, y cada una vuelve a su estado en cuanto su integración carga. Lo mismo con las cámaras.

## Hogar 0.4.21 · Alarma como en la propuesta aprobada

- Ficha: tarjeta de estado con icono en círculo («Desactivada · Lista para activar»), modos en una tarjeta «Activar», teclado en una tarjeta «Código» con el botón dentro, cuenta atrás en anillo al salir y al entrar, tarjeta roja «Alarma disparada» con sensor y hora. La ficha se abre ya completa (no aparecen los botones después); con una conexión lenta se abre a los 1,2 s con el estado conocido.
- «No se pudo activar» solo aparece tras un intento fallido visto en la ficha; ya no se queda para siempre por los sensores que Alarmo guarda del último fallo. Corregido además que un intento rechazado se diera por bueno cuando cambiaba el sensor abierto.
- Ajustes de la alarma: filas enteras con icono y flecha (o +) en lugar de un botón «Cambiar»/«Añadir» por fila; tarjetas un tono más claras que la hoja.
- Sensores: nombre del dispositivo (no el nombre largo de Home Assistant; si un dispositivo tiene dos sensores se añade el del sensor), icono por tipo, sin entidades de configuración, diagnóstico u ocultas (salvo que Alarmo ya las use), y los modos en chips que pasan a otra línea si no caben.
- Persona: campos en una tarjeta y «Déjalo vacío para no cambiarlo» debajo, sin cortarse.
- Probado en la nube (21-12-2026) con Robolectric contra Home Assistant 2026.2 + Alarmo 1.10.20 (capturas en la carpeta del proyecto). Sin probar aún en un móvil ni en la TV reales.

## Casa Server 0.2.29 · Home Assistant ya no se cuelga, avisos sin ntfy aparte

- Cuelgue de 0.2.28: con informes activados en la compilación, Home Assistant dejaba de responder unos segundos después de `core_phase=running`. Causa: el reporter (`casa_reports.py`) leía `state.json` dentro del bucle de eventos mientras tenía su cerrojo cogido; el aviso de llamada bloqueante de Home Assistant volvía a entrar en el reporter y se quedaba esperando ese mismo cerrojo. Probar: arrancar y comprobar durante 10 minutos que Home Assistant sigue respondiendo (Hogar y la interfaz web), y que en `home-assistant.log` aparece como mucho un aviso de llamada bloqueante, sin que el registro se corte después.
- `tests/casa_reports_test.py` reproduce el bloqueo: con el reporter de 0.2.28 se queda colgado, y con este termina.
- Vigilancia: si Home Assistant está en marcha (`core_phase=running`) pero no responde por HTTP durante 90 s, Casa Server lo reinicia y anota `core_unresponsive_timeout`, que llega a Sentry con los registros. Antes solo se comprobaba que el puerto estuviera abierto, y tardó 5 minutos en reaccionar.
- Avisos: Home Assistant entrega directamente los avisos a Hogar y ya no se arranca el servidor ntfy, que se caía con `exit=2` cada minuto. Probar: con Hogar en modo ntfy y en modo Firebase, un `casa_ntfy.send` llega al móvil; en el diagnóstico no aparece `ntfy exit=`.
- Ring: `firebase_messaging` decodificaba `crypto-key` y `salt` sin relleno base64, fallaba con «Incorrect padding» y apagaba su cliente push en cada arranque, así que no llegaban el timbre ni el movimiento al momento. El arranque de Home Assistant ahora tolera la falta de relleno. Probar: tras arrancar no aparece `Incorrect padding, shutting down FcmPushClient`, y al llamar al timbre de Ring el evento llega a Home Assistant en segundos.
- dhcp: en Android no se puede escuchar DHCP (no hay sockets raw ni netlink), así que `aiodhcpwatcher` queda desactivado y ya no sale el `PermissionError` en cada arranque. Se pierde, igual que antes, la detección automática por DHCP.

## Casa Server 0.2.30 · Varios dispositivos Bluetooth a la vez

- El puente Bluetooth de Casa Server (`AndroidGattBridge` + `casa_ble`) admite 4 conexiones a la vez en lugar de una. Android permite unas 7 y el mando del Streamer usa una, así que se dejan huecos libres. Antes, si otro dispositivo BLE tenía el único hueco, el hervidor Xiaomi (`mikettle_ble`) esperaba y fallaba tras dos intentos.
- Si los 4 huecos están ocupados, la conexión espera su turno (por orden de llegada) dentro de su tiempo de conexión, en vez de fallar. Si Android aún está cerrando un enlace ya soltado, responde `bridge_busy` y Home Assistant lo vuelve a pedir cada segundo.
- Un dispositivo tiene como mucho un enlace: si Home Assistant vuelve a conectar con el mismo, el enlace viejo se cierra (`gatt_session_replaced` en logcat). Los enlaces se abren de uno en uno, para no provocar errores 133 de Android.
- Probar: con el hervidor y otro dispositivo BLE conectable (o dos sensores) activos, el hervidor se conecta y actualiza la temperatura sin `Android GATT connection failed` en `home-assistant.log`. En logcat (`CasaBluetooth`) no aparece `gatt_slots_full` en uso normal. Reiniciar Home Assistant con los dispositivos conectados: vuelven a conectar.
- `tests/GattSlotsTest.java` (huecos, reemplazo y cierre) y `tests/gatt_slots_test.py` (cola, reintento con `bridge_busy` y liberación al agotar el tiempo, sin Home Assistant).
- Pantalla de Casa Server: «Notificaciones» pasa a la primera fila (donde estaba «Actualizar») y «Actualizar» a la última fila (donde estaba «Notificaciones»). Probar en TV que el foco recorre las fichas en ese orden y que cada una abre lo suyo.

## Hogar 0.4.26 · Ajustes de la alarma sin esperas y desactivar con huella

- Ajustes de la alarma: se abren al momento con lo último leído (también al volver a abrirlos) y cada cambio se ve en cuanto se toca; Home Assistant se consulta por detrás y la página solo se redibuja si algo cambió desde fuera. «Consultando con Home Assistant…» solo sale la primera vez tras abrir Hogar.
- Códigos › **Desactivar con huella** (Android 11 o más, huella fuerte, solo si se pide código para desactivar): se escribe el código una vez y se guarda cifrado con una clave del Keystore que solo abre la huella (se invalida si se añade o quita una huella). Solo en ese móvil; apagarlo borra el código guardado.
- Ficha activada con huella guardada: aparece sola la huella de Android; «Usar código» deja el teclado. Si el código guardado ya no vale, se borra y la ficha pide volver a activarlo en Ajustes. En la TV y el panel rápido no se ofrece.
- Probado en la nube (21-12-2026) con Robolectric contra Home Assistant 2026.2 + Alarmo 1.10.20 (pantallas; el cifrado y la huella reales no se pueden probar sin un móvil). Sin probar aún en un móvil real.

## Hogar 0.4.27 · Ventilar con temporizador y alarma

- Ajustes › Recordatorios para ventilar: una fila por época con su hora y sus minutos sugeridos (invierno 13:00 · 5 min, primavera 10:30 · 10 min, verano 7:30 · 15 min, otoño 11:30 · 10 min; hemisferio sur desplazado). Tocar una época deja cambiar hora y minutos; «Usar la sugerida» vuelve a la propuesta. Una hora diaria elegida en versiones anteriores se conserva en todas las épocas.
- El aviso trae «Empezar · N min» (minutos de la época) y «Más tarde» (repite en 30 min). Empezar deja una notificación fija con cuenta atrás (+2 min, Terminar), visible con la pantalla bloqueada.
- Al acabar, «Cierra las ventanas» en un canal propio con sonido de alarma y vibración que se repite hasta pulsar Hecho, +2 min o descartarla. Ajustes también tiene «Empezar ahora».
- Si Android no permite alarmas exactas (Android 12+), Ajustes ofrece permitirlas; sin ese permiso la alarma puede llegar algo tarde.
- Compilado en la nube y 176 pruebas unitarias en verde (21-12-2026). Sin probar aún en un móvil real.

## Hogar 0.4.33 · Avisos y visibilidad

- [ ] Con Ring seleccionado, impedir que llegue la prueba de Firebase y comprobar que el canal anterior sigue activo. Repetir con entrega y comprobar que no se mantienen HomePush ni RingWatch.
- [ ] Con el móvil bloqueado, comprobar un aviso y una llamada reales, el tono, el rechazo y la caducidad. Repetir en silencio y revisar la advertencia de Ajustes.
- [ ] Interrumpir la red entre la llegada de la referencia y la consulta del aviso. Verificar recuperación limitada y descarte al cambiar de casa.
- [ ] Ocultar dispositivo, sensor y cámara, reiniciar sin registro disponible y reconectar. No deben aparecer al recuperar estados ni en No disponibles.
- [ ] Comparar títulos y estados de Automatizaciones con Dispositivos. Revisar Ajustes con fuente grande y mando.

## Hogar 0.4.34 y Casa Server 0.2.33

- [x] [Árbol de Ajustes, casos condicionales y evaluación](design/ajustes-0434.md). Raíz y seis grupos en emulador de teléfono.
- [x] Lint de depuración y publicación sin errores ni advertencias. 187 pruebas correctas.
- [x] La compilación de Hogar rechaza un destino de informes inválido. Sin destino se permite compilar con informes inactivos. Se validó la configuración de Hogar contra la 0.4.28 firmada, por separado de Casa Server.
- [x] APK firmada en emulador API 37. Se presentó la pregunta, se eligió «Ahora no» y el arranque en frío conservó la elección.
- [x] Lectura del estado de informes con el lector de Core en otro proceso local y retirada con datos ficticios. 50 comprobaciones Java del servidor, tres programas Python y 70 recursos y bibliotecas idénticos a 0.2.32.
- [ ] Confirmar en hardware el acceso de Core al montaje, reinicio de Matter, mando de TV y recorrido con cuenta real. Verificar por separado la recepción en Sentry en una instalación de prueba con consentimiento.
