# Cómo llevamos el repo

Guía interna de 428 Carpet: cómo se organizan las ramas, las versiones y las releases, y en qué punto está el rediseño.

---

## 1. Ramas

| Rama | Para qué | Reglas |
| --- | --- | --- |
| `1.21.6` | Rama de Minecraft 1.21.6. Desde el 10/12/2026 solo recibe arreglos importantes. | Protegida: solo entra por PR aprobada por un codeowner, no se puede borrar ni hacer push forzado. El admin puede saltarse la regla. |
| `26.3`, `26.4`… | Una rama por versión de Minecraft. `26.3` es la rama principal y por defecto desde el 10/12/2026. | `26.3` tiene el port hecho desde `1.21.6` (con el rediseño). |
| `feature/…`, `fix/…` | Ramas de trabajo para una función o un arreglo. Ahora mismo: `feature/rediseño`. | Salen de la rama de versión en la que se trabaja y vuelven con una PR. Se borran al fusionar. |

### Flujo de un cambio

1. Crear la rama de trabajo desde `1.21.6`: `git switch -c feature/lo-que-sea 1.21.6`.
2. Compilar y probar en local (sección 4).
3. Abrir la PR contra `1.21.6`, revisarla y fusionarla.
4. Borrar la rama de trabajo en GitHub y en local.
5. Si ya hay ramas de versiones nuevas, pasar el cambio hacia delante (sección 2).

Mientras dura una rama larga como `feature/rediseño`, traer de vez en cuando lo nuevo de `1.21.6` para que no se aleje: `git merge origin/1.21.6`.

---

## 2. Varias versiones de Minecraft

Se desarrolla en la versión más antigua que se mantiene y los cambios se pasan hacia las nuevas:

```text
feature/… ──PR──▶ 1.21.6 ──merge──▶ 26.3 ──merge──▶ 26.4
```

- **Fusionar hacia delante:** en `26.3`, `git merge 1.21.6`. Solo hay conflictos donde Minecraft o Fabric cambiaron algo (mappings, API).
- **Cambio que solo vale para una versión:** se hace en esa rama, o se lleva con `git cherry-pick <commit>` en vez de fusionar.
- **Nunca** fusionar hacia atrás (de `26.3` a `1.21.6`): metería código que no compila en la versión vieja.

### Empezar el port a una versión nueva

La rama de la versión nueva sale de la anterior: `git switch -c 26.4 26.3`. Después, en esa rama: cambiar `minecraft_version`, `loader_version`, `loom_version`, `fabric_api_version` y `carpet_core_version` en `gradle.properties`, arreglar lo que no compile y subirla.

La `26.3` remota era una rama vacía sin historial. La local se creó desde `1.21.6` y sustituye a la remota al subirla (`git push --force origin 26.3`).

### Port a 26.3: qué cambió

| Pieza | 1.21.6 | 26.3 |
| --- | --- | --- |
| Nombres | Yarn (`yarn_mappings`) | Mojang. El juego ya no está ofuscado, así que no hay mappings. |
| Java | 21 | 25 |
| Gradle | 8.x | 9.9.3 |
| Loom | `fabric-loom` con remapeo | `net.fabricmc.fabric-loom` 1.19.7, sin remapeo (`implementation`, no `modImplementation`) |
| Mixins | `compatibilityLevel` JAVA_21 | JAVA_25 |

Cambios de API que más código tocaron:

- **Pantallas.** `render`/`renderBackground` pasan a `extractRenderState`/`extractBackground` con `GuiGraphicsExtractor`. La pantalla abierta vive en `minecraft.gui` (`gui.screen()`, `gui.setScreen(…)`), no en `Minecraft`. Por eso los mixins de pantalla están en `GuiScreenMixin` (sobre `Gui`) y `MinecraftClientMixin` solo vigila `resizeGui`.
- **Entrada.** `keyPressed`/`mouseClicked` reciben `KeyEvent` y `MouseButtonEvent`. `KeyMapping.matches(KeyEvent)`. `KeyboardHandler.keyPress(long, int, KeyEvent)` y `MouseHandler.onButton(long, MouseButtonInfo, int)`. La ventana es `getWindow().handle()`.
- **HUD.** El mixin del HUD va sobre `Hud.extractRenderState`, no sobre `Gui.render`.
- **Perímetros en 3D.** El render con `RenderType` y pipeline propios ya no existe. `PerimeterGuide` usa los gizmos de vanilla (`Gizmos.cuboid(…).setAlwaysOnTop()`), emitidos en cada tick del cliente.
- **Diálogos de archivo.** El juego trae LWJGL 3.4 con SDL3 y sin tinyfd. `GuideFiles` usa `SDLDialog` y `SDLMisc.SDL_OpenURL`.
- **Perfiles.** `GameProfileCache` desaparece: se usa `server.services().nameToIdCache()`, que devuelve `NameAndId`. Las skins salen de `SkinManager.get(perfil)`.
- **Objetos.** Contenido de shulkers y bundles llega como `ItemStackTemplate`: `.create()` da el `ItemStack`.
- **Botones del ratón.** 26.3 los renumera (izquierdo 1, central 2, derecho 3; antes 0, 1, 2). Las pantallas no comparan números sueltos: usan `MouseButtons428`.
- **Teclas.** También cambian los códigos de tecla (ahora son scancodes de SDL: Enter 40, Esc 41, Tab 43; antes 257, 256, 258). Nunca se comparan números sueltos: se usa `InputConstants.KEY_*`. Por esto Enter no guardaba las reglas de texto de Carpet.
- **Cachés estáticas del servidor.** En un solo jugador el servidor se para y arranca al cambiar de mundo sin cerrar el juego, pero lo `static` sigue vivo. Las cachés del mapa (`ExplorationMapService`) se vacían en `SERVER_STOPPED`; si no, el mapa de un mundo enseñaba trozos del anterior.
- **Caché del mapa en el cliente.** `MapTileCache` guarda las teselas recibidas (versión y datos comprimidos) en memoria (1024 como mucho) y en disco, en `.minecraft/carpet428/map-cache/<servidor o mundo>/<dimensión>/L.x.z.bin`, leídas y escritas en un hilo aparte. Al abrir el mapa salen al momento, también tras reiniciar el juego. «Recargar lo cargado» y «Vaciar caché del mapa» borran lo de la dimensión.
- **Cómo se carga el mapa.** El servidor no toca chunks cargados ni el hilo del servidor: todo sale de los `.mca` en un hilo aparte (`428 map`). Por cada región guarda un resumen (color sin relieve, altura y agua de cada columna, 512×512) en `world/data/carpet428_map/<dim>/r.X.Z.bin`, junto con la cabecera del `.mca` con la que se pintó. Cuando cambia el `.mca` solo se vuelven a leer los chunks cuya entrada de la cabecera (posición o fecha de guardado) cambió, más los guardados en el mismo segundo que la lectura anterior. Las teselas siempre son de 128×128 y tienen 6 niveles (`MapTiles.MAX_LEVEL` = 5): en el nivel L un píxel es 2^L bloques (0 = 1:1, 2 = una región, 5 = 4096 bloques, 8×8 regiones). El zoom mínimo es 1/2^MAX_LEVEL (0,03×). El cliente elige el nivel según el zoom y dibuja debajo uno dos niveles más alejado para que no se vean huecos mientras carga. La versión de una tesela se calcula con la marca (fecha y tamaño) de los `.mca` que cubre; el cliente recibe la lista de regiones con sus marcas (`ExplorationMapRegionsPayload`) y solo pide las teselas cuya versión no tiene. Mientras alguien tiene el mapa abierto (la petición de estado de cada segundo sirve de aviso), el servidor mira cada 2 s las fechas de los `.mca` y manda solo las regiones que cambiaron; a los 20 s sin noticias deja de mirar. Las teselas van comprimidas (RGB, banderas y altura, unos 6 bytes por píxel antes de comprimir) y el relieve se aplica en el cliente. Los chunks que el propio cliente tiene cargados los pinta él (`LocalMapChunks`, con el mismo `MapPainter`) y tapan a lo del servidor: con el mapa cerrado solo pinta los recién llegados (1 ms por tick); con el mapa abierto los repasa todos en rueda (3 ms por fotograma) para ver cambios de bloques. Un chunk descargado se sigue enseñando 60 s, hasta que el servidor lo guarde. Lo que otros jugadores cambian lejos de ti sale cuando el servidor lo guarda (al descargar el chunk o en el autoguardado). Antes el servidor copiaba en su hilo los chunks sin guardar de cada tesela pedida (`LiveChunk`, `LIVE_QUEUE`, `ExplorationMapService.tick`), pintaba todo a 1:1 y el cliente pedía cada 10 s la lista de regiones y volvía a comprobar cada tesela cada 3 o 30 s; era lento y gastaba tiempo de tick. Se quitó todo eso.
- **Mundos guardados.** Las regiones de cada dimensión están en `dimensions/<namespace>/<dimensión>/region` (antes `region`, `DIM-1/region`, `DIM1/region`). `ExplorationMapService.regionDir` prueba la nueva y cae a la antigua.
- **Paleta de chunks.** En `block_states` cada entrada de la paleta es un string (`"minecraft:dirt"`), ya no un compound `{Name:…}`. `MapPainter.paletteName` lee las dos. Leerlo mal pintaba el mapa de gris (todo «piedra»); los resúmenes y teselas del mapa llevan versión (`MapPainter.FORMAT`) para que esas teselas se vuelvan a generar.
- **Cofres del buscador.** Antes se invocaban `block_display` con un comando. Ahora el servidor manda `FinderMarksPayload` y el cliente (`ChestGuide`) dibuja cajas con gizmos, como los perímetros, la distancia encima de cada cofre (`billboardTextOverBlock`, se oculta a 3 m) y una ruta que esquiva bloques (`ParticlePath`). La ruta ya no son partículas: es una línea de gizmos (gruesa la del cofre más cercano, tenue a través de las paredes) con flechas que avanzan hacia el cofre; andando va a ras de suelo, los escalones y caídas se dibujan como escalera (recto hasta el borde de la celda y luego en vertical) y el final llega a la cara del cofre y sube en vertical, sin diagonales. Las flechas se colocan por distancia y se quedan en su tramo recto. Al llegar a 3 m del cofre se deja de dibujar. Dura 30 s (`FinderHints.MARK_TICKS` = 600). La ruta va **andando** (`findWalking`): celdas con pies y cabeza libres y suelo o agua debajo, solo en 4 direcciones (girar cuesta 0,3 para que salgan tramos largos en L), sube 1 bloque y baja hasta 3, y acaba pegado a un lado del cofre (de 1 por debajo a 3 por encima de los pies). Se dibuja por los centros de los bloques, con giros en ángulo recto. Si vas volando, o a pie no hay camino en 20000 nodos, usa la de antes por el aire (`find`, A* 3D). Para marcar **un solo cofre**: clic en su fila de la pantalla Buscar (lo marca el cliente y cierra la pantalla) o en su línea de `/find` en el chat (ejecuta `/findmark <x> <y> <z>`). Sin el mod en el cliente sigue la ruta recta de partículas.
- **Varios.** `EditBox` ya no tiene `setFilter` (lo pone `UiTextField`). `ChatFormatting.getByName` → `TextColor.parseColor`. La clase del enderman es `Enderman` (antes `EnderMan`). `PhantomSpawner.tick(ServerLevel, boolean)`. `ServerPlayer.getServer()` → `player.level().getServer()`.

### Quién aprueba las PRs

- Los que pueden aprobar están en [`.github/CODEOWNERS`](../.github/CODEOWNERS). Ahora mismo solo `@Ronambulo`.
- Para añadir a alguien: hacerlo colaborador con permiso de escritura y añadir su `@usuario` a esa lista, con una PR.
- GitHub no deja que el autor apruebe su propia PR. El admin fusiona las suyas saltándose la regla: al fusionar, marcar «Merge without waiting for requirements to be met».

El ruleset «Proteger rama principal» cubre la rama por defecto, `1.21.6` y cualquier rama que empiece por `26` a `30` (desde el 10/12/2026). A partir de la `31` hay que añadirla al ruleset.

### Cuando la versión nueva pase a ser la principal

Con `26.3` probada en el juego:

1. ✔ Subir la rama: `git push --force origin 26.3` (sustituye a la vacía). Hecho el 10/12/2026.
2. ✔ Cambiar la rama por defecto del repo a `26.3`. Hecho el 10/12/2026.
3. ✔ Ampliar el ruleset para que cubra `26.*` (y `1.21.6`, que deja de ser la rama por defecto). Hecho el 10/12/2026.
4. Dejar `1.21.6` solo para arreglos importantes.

Si algún día se mantienen más de 3 versiones a la vez, valorar **Stonecutter**. Es un plugin de Gradle que permite tener una sola rama con condiciones por versión.

---

## 3. Versiones y releases

| Dato | Dónde | Ejemplo |
| --- | --- | --- |
| Versión del mod | `mod_version` en `gradle.properties` | `1.0.0` |
| Versión de Minecraft | `minecraft_version` en `gradle.properties` | `26.3` |
| Etiqueta de la release | Tag de Git en el commit publicado | `v0.2.0+1.21.6` |

- La versión del mod sigue `MAYOR.MENOR.PARCHE`. Cuando dos ramas llevan las mismas funciones, comparten el número del mod y solo cambia lo que va tras el `+`: `v0.2.0+1.21.6` y `v0.2.0+26.3`.
- `build.gradle` añade la versión de Minecraft a la del mod, como hace fabric-api: el jar sale como `carpet428-1.0.0+26.3.jar` y Modrinth muestra `1.0.0+26.3`. En `gradle.properties` solo se cambia `mod_version`.
- En Modrinth es un solo proyecto con un archivo por cada versión de juego.

### Sacar una release

1. Subir `mod_version` en la rama de versión, con un PR.
2. Etiquetar el commit fusionado:
   ```powershell
   git tag v1.0.0+26.3 origin/26.3
   git push origin v1.0.0+26.3
   ```
3. Crear la release en GitHub desde esa etiqueta y adjuntar el jar.
4. Subir el mismo jar a Modrinth marcando la versión de Minecraft.

---

## 4. Compilar y probar

```powershell
./gradlew build --no-daemon -q
```

- El jar sale en `build/libs/carpet428-<versión>+<minecraft>.jar`. El `-sources.jar` no se instala.
- Hace falta Java 25. Gradle descarga el JDK solo si no lo encuentra.
- Para probar, copiarlo a la carpeta `mods` del perfil «428 - 26.3» de Modrinth (mundo «Testing»). El perfil lleva fabric-carpet 26.3+v260915 y carpet-tis-addition 1.85.0, además de Litematica, MaLiLib, MiniHUD, Tweakeroo, Sodium e Iris.
- Tests unitarios: `./gradlew test` (JUnit 5 con `fabric-loader-junit`, así que se pueden usar clases de Minecraft como `BlockPos` o `ListTag`). Cubren lo que más se rompe al cambiar de versión: botones del ratón, carpetas de regiones, paleta de chunks, payloads de red y la ruta de partículas. Al portar a otra versión, que pasen antes de probar en el juego.
- Para probar la rama `1.21.6` hace falta otro perfil de 1.21.6.
- `.github/workflows/build.yml` compila con Java 25 en cada push y en cada PR.

---

## 5. Convenciones

- **Commits** en español con prefijo: `feat:`, `fix:`, `chore:`, `docs:`, `refactor:`.
- Las reglas heredadas de Aeternum mantienen sus valores por defecto.
- **Interfaz:**
  - No se muestran botones en gris para funciones desactivadas: o se ocultan o, si eres OP, se pueden activar.
  - El dock solo se abre con Tab, sin retardo.
  - Las funciones del menú 428 (notas, jugadores, accesos rápidos) se quedan en el menú; no se separan en pantallas nuevas.

---

## 6. Rediseño (rama `feature/rediseño`)

Rediseño pantalla a pantalla siguiendo la propuesta de [`design/index.html`](../design/index.html). Esa página muestra cada pantalla como está y como se propone. Regla: **no se pierde ninguna función**. Si algo de la propuesta no se puede hacer con los datos que hay, se deja fuera y se apunta aquí.

### Estado

| Pantalla | Prioridad | Estado |
| --- | --- | --- |
| Menú 428 | P1 | Hecho y probado |
| Guías | P2 | Hecho y probado |
| Proyectos | P1 | Hecho y probado |
| Detalle de proyecto · Materiales | P1 | Hecho y probado |
| Detalle de proyecto · Subregiones | P2 | Hecho y probado |
| Perímetros | P1 | Hecho y probado |
| Mapa de exploración | P2 | Hecho y probado |
| Waypoints | P2 | Hecho y probado |
| Buscar | P2 | Hecho y probado |
| Acciones · paquetes | P2 | Hecho y probado |
| Acciones · editor | P3 | Hecho y probado |
| Inventarios (OP) | P3 | Hecho y probado |
| Inventario de bot / jugador | P3 | Hecho y probado |
| Registro (OP) | P1 | Hecho y probado |
| Stats · Scoreboards (OP) | P2 | Hecho y probado |
| Rules (OP) | P1 | Hecho y probado |
| Pantallas menores | P3 | Hecho y probado |
| Dock de Tab | — | Hecho y probado: propuesta B («panel completo») modular, con ajustes por jugador |

### Base común

- **`UiScreen`** (`client/ui`): fondo, panel centrado que se adapta a la ventana (`computePanel`), marco con título y subtítulo (`drawWindowFrame`), botón × (`drawCloseButton`) y «← Menú» en la cabecera (`isMenuBackHit`). No pausa el juego.
- **`MenuSubScreen`**: base de los apartados que viven solo en el cliente (Waypoints, Buscar, Inventarios, Acciones, nota rápida, tareas, Litematica, paleta). Cabecera de 44 px, pie de 20 px con mensaje, lista de `Hit` para los clics y vuelta a la pantalla anterior al cerrar.
- **`Theme428`**: colores (fondos de tarjeta, bordes, textos, ámbar, violeta OP) y dibujo de panel, tarjeta, cabecera, pie, barra de progreso, chip, barra de desplazamiento, `ellipsize` y el engranaje en píxeles (`drawGear`). `UiButton` (primary, secondary, success, danger, ghost) y `UiTextField` completan la base.
- **Mismo tamaño en todas:** el menú 428 y todos sus apartados usan `computeStandardPanel()`: 780×470 como mucho y, si la ventana es pequeña, el 88 % del ancho y el 85 % del alto. Así la ventana no cambia al ir de una pantalla a otra. Excepciones a propósito: el mapa de exploración (casi toda la pantalla), los ajustes del dock (se ajustan a su contenido), el inventario de bot (las ranuras tienen sitio fijo) y la nota rápida (cuadro flotante).
- **Botones que no se pueden usar:** se ocultan, no se ponen en gris.

### Menú 428 (`Menu428Screen`)

- Secciones agrupadas en **Juego**, **Construcción** y **Admin · OP**, con atajos `1`–`9` y `0`.
- **Teclas propias:** el menú se abre con `K` (`key.carpet428.menu`). Cada apartado (mapa, waypoints, buscar, guías, proyectos, perímetros, acciones, inventarios, stats, registro y rules) tiene además su tecla en Controles, grupo «428 · Apartados», sin asignar por defecto (`ScreenKeybinds.SECTIONS`). Abre el apartado directamente, sin «← Menú» (`Menu428Screen.openDirect`). Solo funciona en el juego, sin otra pantalla abierta. Si la regla del apartado está apagada, el servidor no lo abre; el menú, en cambio, la enciende si eres OP.
- **Buscador:**
  - `/` pone el cursor en él.
  - Enter abre el primer resultado.
  - Esc lo limpia o lo cierra.
- **Contadores** en las secciones: waypoints guardados, proyectos reclamados y un punto verde si hay un perímetro escaneando.
- **Columna derecha:** «Continuar», «Tareas» (editables por OP) y «Mis notas». La tecla `N` añade una nota.
- **Careful break:**
  - Un interruptor más un selector de modo (agachado / siempre), que recuerda el último modo usado.
  - Si la regla está apagada y eres OP, se activa al pulsar.
- **Navegación:** con las flechas, siguiendo la posición en pantalla.
- **Fichas:** el icono crece con la ficha (×1, ×1,5 o ×2 según su alto) y va centrado con el título debajo.
- **Cabecera y pie:**
  - La cabecera muestra los jugadores en línea.
  - Junto al × hay un botón con engranaje que abre los ajustes del dock de Tab (`DockConfigScreen`).
  - El pie muestra la descripción de la sección y los atajos.
- **Fuera:**
  - Las notas no tienen «hecha» en el servidor, así que no hay casillas.
  - El servidor no envía los mspt, así que no salen en la cabecera.

### Guías (`GuideScreen`)

- **Buscador:**
  - Busca en título y contenido.
  - Muestra cuántas coincidencias hay por guía y resalta las líneas.
  - Enter salta a la siguiente coincidencia.
  - `/` pone el cursor en él.
- **Índice «En esta guía»:**
  - Sale a la derecha si hay 2 títulos o más (`#`, `##`, o líneas que empiezan en `\bold`).
  - Al hacer clic salta a esa parte, y marca la sección que se está leyendo.
- **Botón Copiar** en las líneas con un comando (`` `/algo` `` o una línea que empieza por `/`).
- **Markdown completo** (`GuideMarkdown`): títulos `#`–`######`, negrita, cursiva, tachado, código en línea y bloques ```` ``` ```` con botón Copiar, enlaces clicables (piden confirmación), listas anidadas, numeradas y de tareas, citas, avisos `> [!NOTE]`/`[!TIP]`/`[!WARNING]`…, tablas y separadores. Sigue aceptando el formato del MOTD (`\gold`, `old`…).
- **Carpetas:** las guías se guardan en `world/data/carpet428_guides/<idioma>/[<carpeta>/]<título>.md` (un nivel de carpetas). El orden va en `.carpet428_guide_order` y `.carpet428_folder_order`. Lo borrado va a `<idioma>/.papelera/` con la fecha delante, no se pierde.
- **Edición (OP):** crear guías y carpetas, renombrar, mover de carpeta (botón ▤), reordenar con ▲▼ guías y carpetas, borrar con Shift. Autoguardado a los 700 ms.
- **Importar (OP):** botón «Importar» (selector del sistema, varios a la vez) o arrastrar `.md` a la ventana. Cada archivo se copia como guía nueva en la carpeta actual; si arrastras una carpeta, se crea como carpeta de guías. Máximo 100 000 caracteres por guía.
- **Exportar (todos):** esta guía, esta carpeta o todas, a `.md`. Si el sistema no tiene diálogos, se guarda en `.minecraft/carpet428/guias`.
- **Red:** los paquetes cliente→servidor tienen un límite de 32 KB, así que el texto largo se manda en trozos `append` de 8000 caracteres antes de la operación real.
- **Cabecera:** muestra «carpeta › guía», con ES/EN junto a la ×.
- **Teclado:** ↑↓, RePág/AvPág, Inicio y Fin para desplazarse.
- **Se mantienen:** refrescar, ayuda y tooltips. Las guías antiguas con `@categoria` siguen leyéndose, pero ya no agrupan: usa carpetas.
- **Fuera:**
  - El botón «Ejecutar», porque habría que decidir qué comandos son seguros.
  - «Actualizada hace X», porque el servidor no envía la fecha de cada guía.

### Proyectos (`MaterialsScreen`)

- **Tarjetas en dos columnas** (una si la ventana es estrecha), con chip de estado: NUEVO, EN OBRA, CASI (≥ 90 %) y COMPLETO. Los proyectos con varias subregiones muestran «N SECC.».
- **Metadatos:** secciones o subregiones en marcha, dimensión, bloques y quién lo subió.
- **Barras:** Material en verde y Obra en blanco, con etiqueta y porcentaje. Las listas sin plano solo tienen Material.
- **Botones:**
  - «Abrir» lleva al detalle; también se abre al hacer clic en la tarjeta.
  - «HUD» quita o añade ese proyecto al HUD de materiales. Se guarda en `config/carpet428/hud.json` (`hiddenProjects`).
  - «⋯» abre Abrir, Cargar en Litematica (el antiguo «Cargar»), HUD y Eliminar…
- **Eliminar (OP):** pide confirmación en una ventana. Ya no usa Shift.
- **Filtros y orden:**
  - Buscador y filtros Todos / En obra / Míos. «Míos» incluye lo que subiste y lo que tienes reclamado.
  - Orden: lista, progreso o nombre.
- **Subir proyecto (OP):** tarjeta discontinua al final. Para quien no es OP no aparece.
- **HUD global** en el pie: «Activo / Apagado», y la posición con palabras («Arriba dcha.»…).
- **Fuera:** «HUD: Todo / Solo lo que falta». El HUD ya solo muestra lo que falta de lo reclamado, así que esa opción no cambiaría nada.

### Detalle de proyecto · Materiales (`MaterialsDetailScreen`)

- **Cabecera:**
  - «← Proyectos» vuelve a la lista.
  - Resumen «98% material · faltan 2 de 41 ítems».
  - Litematica y las pestañas Subregiones / Materiales siguen arriba a la derecha.
- **Filtros con contador:** Todos / Faltan / Míos / Listos, más «Ver en stacks / Ver en SB». La unidad se recuerda mientras dura la partida.
  - La pestaña Subregiones también lleva contadores y su resumen («N subregiones · X en obra · Y listas»). El resto de esa pestaña está en su propio apartado.
- **Columnas Progreso / Falta / Quién:**
  - La barra va en ámbar si falta material y en verde si está listo.
  - La cantidad sale como «1 SB 22 st» o «86 st 12».
  - «Quién» muestra la cabeza (si el jugador está conectado) y el nombre, o «Tú».
- **Orden:** primero lo que falta, de más a menos. Los listos salen atenuados y sin botón.
- **Botones de fila:**
  - «Lo traigo» reclama el ítem.
  - «Soltar» quita tu reclamo. Un OP también puede quitar el de otros, porque el servidor ya lo permitía.
- **Selección múltiple:** Shift+clic marca filas. «Reclamar N seleccionados» solo aparece si hay alguna marcada.
- **Pie:**
  - Total que falta.
  - «Copiar lo que falta» copia la lista al portapapeles; es lo que la propuesta llamaba «Exportar lista».
- **Fuera:** la columna TOTAL desaparece. El total exacto sigue en la ayuda emergente de cada fila.

### Detalle de proyecto · Subregiones (`MaterialsDetailScreen`)

- **Dos vistas:**
  - **Cuadrícula:** sale por defecto con 16 o más subregiones. Hasta 15 columnas, una celda por subregión, coloreada por estado: libre (gris), en obra (ámbar), tuya (ámbar con borde blanco) o lista (verde). Una franja abajo marca los bloques puestos.
  - **Lista:** una fila por subregión con estado, quién la lleva (cabeza si está conectado), barra y porcentaje. En paneles estrechos solo nombre, estado y porcentaje.
  - El botón «Ver lista» / «Ver cuadrícula» cambia de vista y se recuerda mientras dura la partida.
- **Orden natural fijo** (r2 antes que r10): una subregión no cambia de celda al actualizarse.
- **Selección:** clic elige una; arrastrar elige un rectángulo en la cuadrícula o un tramo en la lista; Shift+clic añade o quita. Clic en un hueco deselecciona.
- **Panel lateral:**
  - Con una: nombre, estado, bloques, barra y quién la lleva.
  - Con varias: cuántas hay de cada estado y el % de bloques.
  - Botones solo si sirven: Reclamar, Soltar (la tuya, o cualquiera si eres OP), Marcar lista, Reabrir. Con varias actúan sobre todas las que encajan.
  - «» Reclamar la siguiente libre» (abajo): coge la primera libre según los filtros, la selecciona y la trae a la vista.
- Pasar el ratón por una celda muestra nombre, estado, quién y bloques.
- Las acciones se ven al momento; si el servidor las rechaza, manda el estado real.
- Quitado de la propuesta: «Mostrar en HUD» e «Ir», porque el mod no tiene esas funciones para subregiones.

### Perímetros (`PerimetersScreen`)

- **Lista de zonas (izquierda):** una ficha por zona con nombre (• si está en el HUD), insignia WE si vigila un World Eater, tamaño y bloques reales en formato corto (12K, 1.2M, 3.5MM = mil millones), y una tercera línea con el % de escaneo, el estado del WE o la dimensión y los chunks. La × para borrar sale al pasar el ratón (solo con permiso).
- **«+ Nueva zona»:** el mod no tiene integración con WorldEdit, así que abre el chat con `/perimeter ` para crearla con el comando. Si algún día se integra WorldEdit, aquí iría «desde selección WE».
- **Cabecera:** pestañas Análisis y Vigilancia, y botón HUD (relleno cuando la zona está fijada).
- **Análisis**, de arriba abajo:
  - Bloques reales de la zona destacados (al pasar el ratón, la cifra exacta y el volumen), esquinas, dimensión y botón «Región ▾» (solo con permiso), que abre el editor de esquinas con Aplicar, Restaurar y Cancelar.
  - **Paleta a contar:** chips con icono, nombre y × (clic para quitar). Si no caben en dos filas, un chip «+N más» abre el selector. A la derecha: «+ Bloque», «Preset ▾» (desplegable: clic carga, × borra; oculto si no hay presets) y «Guardar como preset» (oculto con la paleta vacía).
  - **Escaneo:** barra, chunks hechos / total y tiempo estimado calculado en el cliente. Al terminar: «Completo», hace cuánto y cuántos chunks han cambiado. Botón Update / Cancelar.
  - **Resultados:** barras por bloque con el total (clic resalta o quita todos los grupos de ese bloque), aviso «Parcial» si el escaneo no ha terminado, y debajo los grupos ordenados por distancia (clic para resaltar). «Mostrar todo» / «Ocultar todo».
  - **Total seleccionado:** con algún grupo resaltado, el pie muestra «Seleccionado: N bloques · M de T grupos», sumando solo los grupos resaltados de la zona.
- **Bloques reales:**
  - Los cuenta el servidor en el mismo escaneo (Update), así que no cuesta una pasada extra. No cuentan aire, bedrock, líquidos (agua, lava) ni columnas de burbujas; los bloques anegados sí cuentan.
  - Update funciona ya con la paleta vacía, solo para contar.
  - Después del primer escaneo completo, la cifra se mantiene sola al poner y romper bloques (también con explosiones). Se manda a los jugadores como mucho cada 10 s y se guarda en disco como mucho cada minuto y al parar el servidor.
  - Cambiar las esquinas borra la cifra hasta el siguiente Update. Hasta entonces sale «Sin contar», o «Contando…» durante el escaneo.
- **Resultados** tiene dos pestañas:
  - **Paleta:** los bloques de la paleta, sus totales y sus grupos (como antes).
  - **Toda la zona:** cada tipo de bloque de la zona (todo salvo el aire: también bedrock y las fuentes de agua y lava, no el líquido que fluye; el porcentaje es sobre esa suma), de más a menos, con icono, cifra corta (340K) y porcentaje, sin barras. Al pasar el ratón sale la cifra exacta; al hacer clic se añade a la paleta para buscarlo.
  - El servidor lo cuenta en el mismo escaneo (`Perimeter.composition`) y lo mantiene al día al poner y romper bloques.
- **Vigilancia:** las mismas tres tarjetas de antes (estado, bots y avisos) con botones del tema. «Matar bots» solo sale si hay bots conectados.

### Mapa de exploración (`ExplorationMapScreen`)

- **Cabecera:** «Mapa · Overworld» con las coordenadas del cursor (o del centro), chunk y región. A la derecha, pestañas Overworld / Nether / End y ×. Si se abre desde el menú, lleva «← Menú».
- **Sobre el mapa:**
  - Arriba a la izquierda, las capas como interruptores: Chunks, Regiones, Etiquetas y Waypoints (este último solo si hay waypoints en la dimensión).
  - Arriba a la derecha, «Zonas ▸» pliega o abre el panel lateral.
  - Abajo a la derecha: −, el zoom (clic vuelve a 1×), +, «⌖ Yo» (solo si estás en esa dimensión) y ⚙.
- **⚙ Ajustes avanzados:** «Peticiones: N» (antes «Req»), «Recargar lo cargado» (antes «Limpiar vista») y «Vaciar caché del mapa» (antes «Limpiar todo»), que pide un segundo clic para confirmar.
- **Etiquetas sin solaparse:** se colocan la seleccionada y la del cursor primero y luego de la zona más grande a la más pequeña; la que choca con otra no se dibuja. Al pasar el ratón por una zona se ve su nombre y un tooltip con tamaño y chunks. Con Etiquetas apagado solo salen esas dos.
- **Panel de zonas:** buscador, «Zonas · N» de la dimensión y lista por nombre con su tamaño. Clic en una fila la selecciona y centra el mapa en ella. Clic en una zona del mapa también la selecciona.
- **Seleccionada:** nombre, tamaño y chunks, y botones Ir (centra y ajusta el zoom), Editar y Borrar (solo OP). Borrar pide un segundo clic. El formulario de editar ya no tiene botón de borrar.
- **Crear zona (OP):** clic derecho y arrastrar, igual que antes. Clic derecho sobre una zona la abre para editar.
- **Aspecto del terreno (`MapPainter`, igual en servidor y cliente):** relieve con luz desde el noroeste según la pendiente y un leve tono por altura. El agua es transparente: se ve el fondo y se oscurece con la profundidad, y las orillas se marcan. Hierba, helechos, caña y hojas toman el color de su bioma (abeto y abedul tienen el suyo fijo), y el agua también. El resto usa el color de mapa del bloque con una variación mínima. Barreras, luz y cristal no tapan el suelo. Los resúmenes y teselas guardados llevan la versión del pintado (`MapPainter.FORMAT`), así que al cambiarlo se regeneran solos.
- **Waypoints:** los de la dimensión que se ve salen como marcador de 14×14 con su icono (o el de la dimensión) y borde de su color, y el nombre debajo si Etiquetas está encendido. Al abrir el mapa se pide el estado del dock para tenerlos al día. Tooltip con nombre, coordenadas, distancia (si estás en esa dimensión) y «Clic: ir». Clic sin arrastrar teletransporta en creativo o espectador y cierra el mapa; los marcadores tapan a las zonas para el clic y el tooltip.
- **Jugadores:** cada uno es su cara (8×8, `PlayerFaces`) con una flecha en pixel art que gira a su alrededor hacia donde mira (`drawPlayers` / `drawArrow`). La flecha son píxeles fijos (no cambia con el zoom) y tiene 8 posiciones: dos dibujos, `ARROW_UP` y `ARROW_DIAGONAL`, y el resto sale de girarlos 90°. El borde de la cara y el contorno de la flecha llevan el color de esa persona en la barra de localización (`locatorColors`: el color de su icono si el cliente lo sigue, si no el que sale de su UUID, como hace `LocatorBar`); blanco al pasar el ratón. Tu flecha va rellena de blanco y la de los demás de gris; tú vas encima; los demás llevan su nombre debajo (con «Etiquetas» o al pasar el ratón). Tooltip: nombre, coordenadas y distancia.
  - Los que el cliente ve salen con su posición al momento. Con la regla `mapShowAllPlayers` (activa por defecto, carpeta «HUD y menú») el servidor manda además a todos los de la dimensión en la respuesta de estado, como mucho cada 2 s por jugador (`hasPlayers` dice si la respuesta los trae); si deja de llegar la lista se queda la última posición conocida, y quien sale del servidor (ya no está en el tabulador) se quita al momento; apagada, solo se ve a quien tienes cerca. Los espectadores solo los ve otro espectador.
- **Bioma:** el nombre del bioma bajo el ratón (o del centro) va al principio del subtítulo. Si el cliente tiene el chunk cargado lo saca él; si no, lo pide el estado (`MapStatus`). La respuesta trae los biomas de todo el cuadrado de 64×64 bloques (alineado) que contiene el punto, uno por celda de 4×4 (la resolución real de los biomas): paleta + 256 bytes. El cliente los guarda por cuadrado (`BIOME_AREAS`, hasta 4096, se vacía al cambiar de conexión) y solo pide cuando el ratón entra en un cuadrado que no tiene (como mucho cada 110 ms) o cada 2 s para jugadores y mspt; mientras llega, se queda el último bioma mostrado. El servidor ignora las peticiones que llegan a menos de 100 ms de la anterior del mismo jugador. El servidor usa la superficie si el chunk está cargado; si no, lo saca del resumen de la región (`data/carpet428_map/.../r.X.Z.bin`), que guarda junto a colores y alturas el bioma de superficie de cada columna (paleta de hasta 255 ids + un byte por columna). Las celdas de chunks en memoria se sacan en el hilo del servidor; las demás se rellenan en el hilo del mapa (`savedBiomes`) y responde después desde el hilo del servidor; si el resumen está al día no se lee el .mca. Cambiar el formato del resumen sube su `MAGIC` (ahora `0x428E`), y los resúmenes viejos se regeneran solos. Donde no hay chunk guardado no dice nada. No se usa `level.getBiome`: difumina con los cuartos vecinos y los que caen en chunks sin cargar salen como Plains (en el borde de lo cargado); el servidor y el cliente leen `chunk.getNoiseBiome` del propio chunk. Además, en el cliente `hasChunk` da cierto para chunks que no tiene y `getChunk` devuelve un `EmptyLevelChunk` con bioma Plains: se descarta ese caso y entonces se usa la respuesta del servidor. En el servidor se usa `getChunkNow` (solo chunks completos en memoria).

Paleta de `block_states` en 26.3: lista mixta de strings (bloques con propiedades por defecto) y compounds `{id, properties}` (hojas, troncos tumbados…). `paletteName` lee string, `id` y el `Name` antiguo; antes se leía solo `Name` y las hojas salían como aire (árboles sin copa en el mapa del servidor). Subir `MapPainter.FORMAT` (ahora 4) invalida resúmenes y cachés de teselas.
- **Pie:** mspt y «cargando N» a la izquierda, atajos a la derecha (Espacio: tu posición, F: 0,0).

### Waypoints (`WaypointsScreen`)

- **Mismo tamaño que el resto de pantallas.** Cabecera: «N puntos · compartidos», orden **Cerca / A-Z** y ×.
- **Campo único:** filtra la lista mientras escribes. Si el texto es un nombre válido aparece «+ Aquí» (o Enter), que guarda el punto en tu posición y **abre directamente el selector de icono** («Omitir» lo cierra). Si ya existe, el botón pasa a «↻ Aquí» y pide un segundo clic («¿Mover?»). Con caracteres no válidos el botón se oculta y el pie explica por qué.
- **Lista agrupada por dimensión**, la tuya primero. Cerca ordena por distancia (con la equivalencia Nether ↔ Overworld ×8 en las otras dimensiones), A-Z por nombre.
- **Fila de dos líneas:** icono (o cuadro de color), nombre y flecha + distancia si estás en su dimensión; debajo, coordenadas y la equivalencia «≙ OW / ≙ Nether». Tooltip en el nombre con quién lo guardó.
- **Acciones en la propia fila, sin menú ⋯:** clic en el icono (icono y color), **Dock** (resaltado si está fijado), Copiar, Ir (solo creativo o espectador), ✎ renombrar en la fila (Enter guarda, Esc o clic fuera cancela) y × borrar, que pasa a «¿Borrar?» y pide un segundo clic.
- **Selector de icono:** 8 colores arriba (se ven cuando no hay icono), buscador y rejilla con todos los bloques y objetos del juego (Enter elige el primero). «Sin icono» lo quita.
- **Servidor:** `/waypoints rename <nombre> <nuevo>`, `/waypoints color <nombre> <color>` y `/waypoints icon <nombre> <bloque|objeto>` (`minecraft:air` lo borra). Color e icono se guardan en `waypoints.json` y se mantienen al mover un punto con `add`. `/waypoints tp` funciona en creativo y en espectador.
- **Dock fijado:** se guarda en el cliente, por servidor, en `config/carpet428/dock_waypoints.json`; renombrar conserva el sitio y borrar lo quita.

### Dock de Tab (`DockOverlay428`)

Propuesta B («panel completo») de `design/index.html#dock`, modular. Hasta tres tarjetas abajo (notas, principal y waypoints), alineadas por abajo. Sin waypoints, el grupo se centra. Con waypoints, la principal se centra sobre la hotbar, con las notas a su izquierda y los waypoints a su derecha. Si así no cabe, se centra el grupo, y si tampoco cabe en una fila, las notas suben encima.

- **Tarjeta lateral (150 px):** «TAREAS» del MOTD (hasta 3, numeradas en ámbar, 2 líneas como mucho) con ✎ para editarlas (solo OP; sin tareas el OP ve «Sin tareas.»). Debajo, «MIS NOTAS (n)» con • (dejar las notas en pantalla) y + (nueva nota); cada nota lleva × para borrarla. La lista se desplaza con la rueda. Las notas no se pueden marcar como hechas: el servidor solo tiene `add` y `delete`.
- **Tarjeta principal:** cabecera con logo, «428» y tiempo activo a todo lo ancho. Su anchura sale del contenido (rejilla, fila rápida o un mínimo para la cabecera). Debajo, la rejilla de 4 columnas con los mismos apartados y orden que el menú 428 (Juego, Construcción y Admin · OP, cada grupo en su fila). Si Juego no cabe en una fila (con la ficha Menú 428 encendida son 5), Juego y Construcción van seguidos y lo que sobra baja a la fila siguiente, sin ensanchar el dock. Los de OP llevan borde violeta.
- **Atajos:** con el dock abierto, `1`–`9` abren los nueve primeros y `0` el último (Rules para OP); los que quedan entre el noveno y el último no llevan número (Registro, o también Stats con Menú 428 encendida). Esas teclas no cambian de slot mientras el dock está abierto.
- **Reglas apagadas:** como en el menú, un OP ve todos los apartados. Si la regla está apagada, la ficha lleva un punto ámbar y un tooltip; al abrirla se activa la regla (`/carpet <regla> true`).
- **Fila rápida** al pie de la tarjeta principal: dimensiones (creativo o espectador), `/cs` y rotura cuidadosa (off → sneak → always), cada uno con tooltip. Al final, pegados a la derecha, SMP / CMP / MMP (se quitó PMP).
- **Tarjeta de waypoints (derecha, 120 px):** solo aparece si hay alguno fijado; si no, las otras dos tarjetas quedan centradas. Una fila por waypoint con icono (sin icono propio: hierba, netherrack o piedra del End), nombre y distancia si estás en su dimensión. Si no caben todos sin desplazar, pasa a rejilla de iconos (5 por fila, «WAYPOINTS (n)», punto gris si están en otra dimensión). Se desplaza con la rueda. El tooltip muestra nombre, dimensión, coordenadas, distancia y «Clic: ir». El clic hace `/waypoints tp` en creativo o espectador; en survival solo informan.
- **Ficha «Menú 428»:** primera de los apartados, delante de Guías, con estrella del Nether; abre el menú 428. **Apagada por defecto**: se enciende en los ajustes.
- **Ajustes por jugador (`DockConfig428`, `DockConfigScreen`):** se abren con el engranaje del menú 428.
  - Un interruptor por pieza: cabecera, servidores, cada apartado (incluida Menú 428), dimensiones, `/cs`, rotura cuidadosa, tareas, notas y waypoints. Solo salen las piezas que ese jugador puede tener (las de OP, solo a OP).
  - Pantalla en dos columnas de tarjetas: **Apartados** a la izquierda; **General**, **Fila rápida** y **Paneles** a la derecha. Cada tarjeta lleva «n/m» encendidas y «Todos / Ninguno».
  - Cada apartado encendido enseña la tecla 1-0 que tendrá en el dock, y se renumera al tocar los interruptores. Las piezas apagadas salen con el nombre oscurecido.
  - Las filas se aprietan (de 20 a 14 px) si la ventana es baja. El pie explica la pieza bajo el ratón y tiene «Mostrar todo», que lo enciende todo, también Menú 428.
  - Se guarda en `config/carpet428/dock.json`, en el cliente y para todos los servidores: `hidden` con lo oculto (lo nuevo sale visible) y `enabled` con lo que va apagado por defecto y se ha encendido (hoy solo `tile:menu`).
  - El dock se recoloca con lo que quede y las teclas 1-0 se renumeran con los apartados visibles. Si se oculta todo, Tab enseña al menos la cabecera. El cartel al entrar no se filtra.
- **Al entrar:** el cartel de 5 s muestra la cabecera y las tareas, con la barra ámbar de progreso.
- **Se mantiene:** dock fijado desde el logo (Esc cierra), 150 ms de gracia al abrir, el Tab pulsado no se cuela en la pantalla elegida y las notas fijadas arriba a la izquierda con el dock cerrado.

### Buscar (`FinderScreen`)

- **Fila del ítem:** cuadro con el icono del ítem escrito (id o nombre exacto en el idioma del cliente; «?» si no se reconoce), campo, **Buscar** (botón principal, blanco) y **Contar ⇧↵**. Enter busca, Shift+Enter cuenta.
- **Autocompletado** con el registro de ítems del cliente: hasta 6 sugerencias con icono, id y nombre traducido (por id o por nombre, sin tildes). ↑/↓ eligen, Tab o clic completa, Enter completa si hay una elegida, Esc la cierra.
- **EN:** «Cerca (20)», cada almacén escaneado y **Todos** (solo con dos o más almacenes). El lugar elegido se recuerda en la sesión. Sin almacenes, una línea explica que solo se busca a 20 bloques.
- **Resultado en la pantalla**, ya no en el chat. Tarjeta con icono, nombre y total en **SB / stacks** (`3 SB 14 st (6.040)`, según el tamaño de stack del ítem). Debajo, «N contenedores en …» y la lista de cofres ordenada por distancia: tipo, coordenadas, cantidad (`27 st +5`) y metros, o la dimensión si estás en otra. Con «Todos», cada fila lleva el almacén. Rueda para desplazar; el servidor manda como mucho los 300 más cercanos.
- **Contar** enseña solo la tarjeta del total. **Buscar** enseña además la lista.
- **Marcar cofres** lanza la ruta y las cajas de `/find` (30 s), solo en los de tu dimensión. Antes, Buscar marcaba siempre; ahora es un botón aparte.
- **Clic en una fila** (cofres de tu dimensión) marca solo ese cofre y cierra la pantalla para seguir la ruta.
- **Recientes:** chips con icono de las últimas 8 búsquedas de la sesión; clic busca otra vez.
- **Cabecera:** «en main_storage · N contenedores revisados al buscar». No hay «escaneado hace…»: cada búsqueda vuelve a leer los cofres (como `/find`), así que el dato siempre es actual.
- **Pie:** atajos y, para OP, `/finder scan <pos1> <pos2> <nombre>` · `/finder list`.
- **Red:** `finder_query` (cliente → servidor: lugar, texto, marcar) y `finder_result` (JSON). Hacen el mismo cálculo que `/find` y `/count` en `FinderNetworking`; `__all__` recorre todos los almacenes. Si el servidor no tiene el paquete, la pantalla usa los comandos de antes y el resultado sale en el chat.

### Acciones · paquetes (`CommandPacksScreen`)

- Base `MenuSubScreen`: cabecera «ACCIONES» con «N paquetes · M granjas encendidas».
- Fila de arriba: filtro (nombre y descripción) y chips **Todos / Granjas / Bots / ★**.
  - Con «Todos» y sin filtro, la lista sale agrupada bajo etiquetas: ★ Favoritos, Granjas, Bots y Otros.
  - «Granjas»: nombres con «farm»/«granja» o pares On/Off que no son de bots. «Bots»: algún paso empieza por `/player`.
- Filas de una línea: nombre en blanco, chip ON/OFF (verde si está encendida) y, en gris, la descripción o el primer comando, los pasos y la última ejecución («hace 2 h por X»).
- Los pares **X On / X Off** se agrupan solos en una fila con «▶ On» y «■ Off». Si además existe «X Once» (o «X 1x»), se añade como botón «1×».
  - Se agrupan si el nombre base coincide sin espacios ni guiones, por ejemplo «Blaze Farm Off» con «BlazeFarm ON».
  - El estado lo decide cuál de On/Off se ejecutó el último. El botón verde es la acción que toca (encender si está apagada o no se sabe). Los demás botones son grises y el ⋯ va sin borde.
  - «Nunca ejecutado» aparece en los pares que no se han lanzado nunca.
- Clic en la fila: abre el editor (en los pares, el de On).
- Menú **⋯**:
  - Editar (o «Ver» sin permisos). En los pares hay una entrada para cada paquete.
  - Añadir o quitar de favoritos.
  - Duplicar y Borrar, solo para OP. Borrar pide un segundo clic de confirmación.
  - El antiguo «×» con Shift ya no existe.
- «+ Nuevo paquete» en el pie, solo para quien puede editar. Pone un nombre único («Nuevo paquete 2»…).
- Favoritos: solo en el cliente, por servidor, en `config/carpet428/action_favorites.json`.
- Servidor:
  - `CommandPack` gana `lastRun` (epoch ms) y `lastBy`.
  - `CommandRunner.start` los anota con `CommandPackStore.markRun` y reenvía la lista a todos. Vale tanto desde la pantalla como con `!!nombre`.
  - `CommandPackStore.replace` ignora los valores que mande el cliente y conserva los del servidor.

### Acciones · editor (`CommandPackEditorScreen`)

- Base `MenuSubScreen` con cabecera propia: «← Acciones», nombre del paquete (● ámbar si hay cambios) y «Guardado / Sin guardar · N comandos · X s en total». La × cierra el menú entero.
- Nombre y descripción en una fila. Los comandos se ven con la raíz en violeta y los selectores `@` en azul, recortados por la derecha. Clic en un paso para editarlo en línea; Enter o clic fuera lo cierran.
- Las esperas son un chip «⏱ N s» entre pasos (clic para cambiarlas, × al pasar el ratón). Valores de 0 a 3600 s, como pide el servidor.
- Autocompletado automático como el del chat (`ChatInputSuggestor`): al escribir un comando salen las sugerencias debajo del campo (o encima si no caben). Tab o flechas para elegir y completar, igual que en el chat; se colorean los argumentos.
- Validación con el árbol de comandos del cliente: «⚠ comando desconocido», «no se entiende «…»» o «comando incompleto». Solo avisa, no impide guardar.
- Por paso (OP): asa ⠿ para arrastrar y reordenar, ▶ para probar ese comando (se ejecuta como el jugador, no como servidor) y ⋯ con editar, duplicar, subir/bajar, añadir espera debajo, convertir en espera/comando y borrar.
- Debajo de la lista: «+ Comando», «+ Espera» y «Pegar varios…», que añade una línea por comando del portapapeles («espera 2» o «wait 2» crea una espera).
- Pie: «Eliminar» en rojo a la izquierda (pide un segundo clic), «▶ Probar» y «Guardar Ctrl S» en verde. Probar con cambios guarda antes de ejecutar, porque el servidor ejecuta la versión guardada.
- Al guardar se quitan los comandos vacíos y se comprueba que el nombre no esté repetido. Salir con cambios pide confirmación (segunda pulsación); si el paquete era nuevo y no se guardó, desaparece.
- Solo lectura (no OP): sin asas, ▶, ⋯, añadir, Eliminar ni Guardar; queda «▶ Probar».
- No hay selector de etiqueta: la categoría (Granjas/Bots) se deduce sola en la lista.

### Inventarios (`InventoriesScreen`)

- Subtítulo con el recuento: «N jugadores · M bots conectados».
- Un solo campo que filtra todo; «Abrir» en verde. Enter o Abrir abren la coincidencia exacta, si no la primera que coincide y, si nadie coincide, el nombre escrito como cuenta offline.
- Secciones **Jugadores** y **Bots** con tarjetas (cara, nombre, chip BOT violeta, «tú») y la letra del modo de juego: S, C (en ámbar), E, A; al pasar el ratón por la letra sale el nombre del modo.
- Sección **Offline**: chips con las cuentas del Registro que tienen playerdata y no están conectadas. Las abiertas hace poco van primero con ↺ (se recuerdan mientras el juego está abierto).
- Bots y offline salen del Registro: la pantalla pide `inventories` y el servidor manda la instantánea del Registro sin abrir pantalla ni suscribir al jugador. Si `commandStats` está apagado, todos salen como jugadores y no hay lista offline (se puede escribir el nombre).
- Lista con scroll por píxeles, rueda y barra arrastrable.

### Inventario de bot / jugador (`BotInventoryScreen`)

- Marco oscuro Theme428 en lugar del gris vanilla. Cabecera con «← Inventarios» (vuelve a la lista), nombre, chip BOT / EN LÍNEA / OFFLINE y una línea con dimensión y coordenadas (si el bot está a tu alcance) o «se guarda al cerrar» en offline.
- Fila superior: modelo, armadura y offhand en una fila, **mano principal** como 9 ranuras con el objeto de cada una (la activa en ámbar; clic para cambiarla) y **modo** con palabras. Creativo no aparece si no tienes permiso.
- Inventario y ender chest lado a lado; tu inventario debajo. La ranura activa también se marca en la barra rápida.
- Abajo a la derecha: nota de estado, «Traer aquí» (solo bots, OP; hace `tp <bot> <tú>`) y «Expulsar…», que pide un segundo clic en 3 s para confirmar.
- «Dar OP» / «Quitar OP» encima (jugadores y bots conectados), solo si tienes nivel 3; ejecuta `/op` o `/deop` con tus permisos. Si el objetivo es OP sale un chip OP ámbar en la cabecera.
- Las posiciones de los slots están en `BotInventoryScreenHandler`, que comparten cliente y servidor.

### Nota rápida (`TodoQuickInputScreen`)

- Cuadro flotante sin oscurecer el juego. Enter guarda y cierra; **Shift+Enter** guarda, vacía el campo y deja el cuadro abierto para otra (el título cuenta las guardadas).
- Debajo, las 3 últimas notas (de `DockOverlay428.todos()`, lo que mandó el servidor) y «+N más» si hay más.
- Clic fuera o Esc cierran.

### Tareas del MOTD (`MotdTasksScreen`)

- Base `MenuSubScreen`. Arriba, **vista previa del banner** con las 3 primeras tareas tal y como se ven al entrar.
- Lista de filas con el texto ya formateado; las 3 primeras con el número en ámbar. Clic en una fila para editarla en línea; Enter o clic fuera terminan, y una fila vacía se borra sola.
- Al editar sale la barra de formato: 14 colores, negrita, cursiva, subrayado, tachado y «Quitar formato». Con texto seleccionado aplica el formato solo a ese trozo (añade `
eset` detrás); sin selección inserta el código en el cursor.
- Asa ⠿ para arrastrar y reordenar; × al pasar el ratón para borrar.
- «+ Nueva tarea», contador «N / 64» y «Guardar Ctrl S» en verde (solo con cambios). Salir con cambios pide un segundo Esc.
- Si llegan tareas del servidor mientras editas o tienes cambios, no se pisan. Solo lectura (no OP): sin edición, asas ni botones.

### Subir desde Litematica (`LitematicPickerScreen`)

- Base `MenuSubScreen`. Buscador, orden **Recientes / Nombre** y «Actualizar» (vuelve a leer los placements de Litematica).
- Tabla Nombre · Tamaño · Bloques · Fecha. Tamaño (x×y×z), bloques y fecha salen de los metadatos del `.litematic`, leídos en segundo plano y guardados en caché; debajo del nombre, origen, rotación y archivo, y debajo del tamaño los KB (en rojo si pasa de 976 KB).
- Al elegir un placement se rellena el título con su nombre (si no lo habías cambiado). Avisa en ámbar si ya hay un proyecto con ese nombre («se reemplazará») y enseña el nombre final si el servidor lo va a limpiar.
- «Subir proyecto» en verde solo cuando hay placement, título y el archivo cabe; si no, la razón sale encima del campo. Doble clic en la fila o Enter también suben.

### Paleta de bloques (`BlockPalettePickerScreen`)

- Base `MenuSubScreen`; el subtítulo dice el perímetro y cuántos bloques tiene la paleta.
- Arriba, **En la paleta** (clic para quitar) y **Recientes** (los últimos que has tocado en la sesión y no están en la paleta).
- Pestañas Todos · #Tags · Minerales · Madera · Piedra · Tierra · Especiales (lava, agua, portales…), más el buscador.
- Rejilla con marca verde en los que ya están; al pasar el ratón, nombre, id y si el clic añade o quita. Cada clic se manda al servidor al momento; «Listo» vuelve a Perímetros.

### Reglas (`CarpetRulesScreen`)

- **Cabecera:** «N reglas · M modificadas» y el selector «Al cambiar: guardar en carpet.conf / solo esta sesión ▾». Sustituye a «Guardar Default: SÍ/NO» y se recuerda mientras dure la partida.
- **Barra lateral:**
  - Arriba: Todas, ★ Favoritas y Modificadas (con punto ámbar), cada una con su número.
  - Grupo **428**: solo las reglas propias (`Settings428`, hoy solo `syncmaticaSync`).
  - Las reglas de `Carpet428Settings` vienen de AeternumCarpet: salen como mod **Aeternum** dentro de Mods, con sus carpetas (Comandos, HUD y menú, Bots, Mundo y mecánicas) al desplegarlo.
  - Grupo **Mods**: Carpet, Carpet Extra, TIS Addition… sin repetir «Todas / Modificadas» dentro de cada mod.
  - Cada mod se despliega (▸/▾) con sus categorías (Creative, Survival, TNT…) y el número de reglas. Clic en el mod: lo selecciona y lo abre; clic en la flecha o en el mod ya seleccionado: lo pliega.
- **Buscador:** nombre, descripción, categoría y mod.
- **Filas:**
  - Punto ámbar si la regla está modificada, nombre y el mod en gris, descripción en una línea.
  - Control según el tipo: interruptor para booleanos, desplegable para reglas con opciones cerradas, campo para números y texto (Enter aplica, Esc cancela).
  - «↺ valor» explícito para volver al default; solo sale si la regla está modificada.
  - ★ a la izquierda para fijarla en Favoritas. Se guarda por servidor en `config/carpet428/rule_favorites.json`.
  - Clic en la fila: se expande con la descripción completa, «Por defecto · Categorías» y «Copiar /carpet …» (copia el comando con el valor actual).
- **Pie:** leyenda del punto ámbar y de la ★; los mensajes del servidor salen ahí unos segundos.

### Stats y Registro: dos pantallas

Antes eran una sola («STATS ADMIN» con pestañas). Ahora:

- **Stats** (`StatsScreen`): solo scoreboards. Entrada «Stats · Scoreboards y objetivos» en el menú.
- **Registro** (`RegistryScreen`): registro de UUIDs, archivos raros, consulta por nick, detalle de jugador, migración y guía. Entrada «Registro · Jugadores, bots y archivos» en el menú y en el dock.
- Las dos usan el mismo `StatsDataPayload`. El cliente abre Registro si `RegistryScreen.openNext` está activo; si no, Stats. El servidor acepta `stats` y `registry` en `ScreenOpenRequestPayload`.
- Cada una tiene un botón en la cabecera para saltar a la otra, y se conserva el «← Menú».

### Stats (`StatsScreen`)

- **Cabecera:** «N objetivos · X en sidebar» y botón «Registro».
- **Barra lateral:** buscador y «+», grupos Fijados / Todos / Resto con el hueco de sidebar como chip y la fila de interruptores ae-*. Clic derecho en un objetivo: Editar, Mostrar/Quitar del sidebar, Borrar… (con confirmación en rojo).
- **Vista:** nombre y datos del objetivo, Editar y «···» (limpiar ae-*, con confirmación), buscador de entradas, orden, filtros con contador, fila Σ Total y lista con posición, barra y valor abreviado. Clic en el valor para editarlo; × borra con dos clics.
- **Pie:** estado, «Mostrar en sidebar» (solo si no está) y Refrescar; en el formulario, Crear/Guardar y Cancelar. Esc cierra el menú, la edición o el formulario.
- **Caras:** las entradas que parecen jugadores (`[A-Za-z0-9_]{1,16}`) llevan su cara. Clic en la cara o el nombre abre su vista de jugador.
- **Modo Jugadores** (selector «Objetivos | Jugadores» bajo el buscador):
  - La barra lateral lista los jugadores con alguna puntuación, más los del registro con archivo de stats y los conectados. Lleva la cara y en cuántos objetivos salen (sin número si no salen en ninguno). El buscador filtra por nick; el «+» se oculta.
  - El panel muestra cara grande, nombre, tipo (HUMAN/BOT…), nº de objetivos, primeros puestos, tiempo jugado y si está conectado.
  - Debajo van chips de categoría: General, Minados, Usados, Crafteados, Rotos, Recogidos, Soltados, Mobs y Muertes. Son las mismas estadísticas que el detalle de jugador de Registro, con icono, nombre y valor formateado. Al final está «Puntuaciones». Solo se ven los chips con datos.
  - En «Puntuaciones» hay una fila por objetivo con puesto (#1 oro, #2 plata, #3 bronce), «de N», barra respecto al máximo del objetivo y valor. Clic en una fila abre ese objetivo.
  - Las estadísticas se piden con `request_player_detail` (la misma acción que usa Registro) en cuanto se conoce la UUID del jugador. `PlayerDetailPayload` llega a `StatsScreen.acceptPlayerDetail`. Los nombres, iconos y formatos salen de los helpers de `RegistryScreen` (`PLAYER_STAT_CATEGORIES`, `resolveStatDisplayName`, `resolveStatIconStack`, `formatStatValue`). Sin UUID solo hay «Puntuaciones».
  - Servidor: acciones `list_score_players` y `select_score_player`; responden con `ScoreboardDetailPayload` usando las claves `StatsNetworking.PLAYERS_KEY` y `PLAYER_KEY_PREFIX + nick`. Los holders que empiezan por `#` no cuentan para el puesto.
- **De dónde sale la cara** (`PlayerFaces`): si está conectado, la skin de la lista de jugadores; si no, la UUID del registro (o del jugador conectado) se pide una vez a Mojang y se guarda en memoria. Cuentas offline o sin UUID: skin por defecto.

### Registro (`RegistryScreen`)

- **Cabecera:** «N UUIDs · M anomalías» (anomalías en rojo). Botones «?» (guía), «Consulta», «Archivos (n)» (solo si hay archivos raros) y «Stats». El botón de la vista abierta queda resaltado y vuelve al registro; Esc también.
- **Barra lateral agrupada:** Tipo (Todos, Humanos, Bots, Sin clasificar), Cuenta (Online, Offline) y Revisar (Anomalías en rojo, Sin nombre, Con nombre), cada uno con su número.
- **Tabla:** buscador «Nombre o UUID…», orden y columnas JUGADOR · TIEMPO · MINADOS · CRAFTEOS · TIPO.
  - ● verde = cuenta online (v4), ○ gris = offline (v3). Después va la cara del jugador (`PlayerFaces`, igual que en Stats). La UUID sale al pasar el ratón por el nombre.
  - Filas con anomalía: borde rojo y chip «falta stats» / «sin archivos»; clic en el chip la subsana.
  - UUID online sin nombre: chip «Consultar» que pregunta a Mojang.
  - Tipo como chip «HUMANO ▾»: clic para rotar Sin clasificar → Humano → Bot.
  - × al pasar el ratón: borra entrada y archivos con dos clics (ya no hace falta Shift).
  - Clic en la fila: detalle del jugador (Estadísticas, Inventario / Ender, Migrar, TP última pos., Abrir editor inv.).
- **Pie:** estado o progreso de la consulta masiva, Re-escanear, «Consultar online» (solo si hay UUIDs online sin nombre; «Cancelar» mientras corre) y «Subsanar N…» (solo si hay anomalías), que abre un diálogo con las reglas y la lista de lo que se va a subsanar.
- **Archivos raros:** igual que antes; «Borrar todo» ya no pide Shift, sino un segundo clic («¿Confirmar?»).
- Los botones que antes salían en gris (TP sin posición, opciones de migración no disponibles, Asignar/Borrar/Detalle en Consulta) ahora se ocultan.

### Al terminar el rediseño

1. ~~Probar en juego todas las pantallas cambiadas.~~ Hecho.
2. ~~Traer lo último de `1.21.6` a `feature/rediseño` y resolver conflictos.~~ Hecho.
3. ~~Sacar de borrador la PR de `feature/rediseño` contra `1.21.6`~~ ([#3](https://github.com/Ronambulo/428Carpet/pull/3), lista para revisar).
4. Después, pasar los cambios a las ramas de versiones nuevas si ya existen.
