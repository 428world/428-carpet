# Desarrollo

## Ramas

- Rama principal: la de la serie de Minecraft del servidor (ahora `26.4`, que vale para todos los parches 26.4.x). Es la rama por defecto y donde se desarrolla.
- `feature/…` y `fix/…`: salen de la principal, vuelven por PR y se borran al fusionar.

Las ramas de versión no se pueden borrar ni recibir push forzado (ruleset «Proteger rama principal», que cubre de `26*` a `30*`).

Cuando el servidor cambie de serie (de 26.4 a 26.5), se crea la rama nueva desde la principal y pasa a ser la principal.

## Versión nueva de Minecraft

Para un parche (26.4.1) no se crea rama: una PR a `26.4` con los pasos 2 y 3, cambiando también el id de Carpet en `build.gradle`. El jar y la tag llevan la versión completa (`+26.4.1`). Para una serie nueva:

1. `git switch -c 26.5 26.4`
2. En `gradle.properties`: `minecraft_version`, `loader_version`, `loom_version`, `fabric_api_version`, `carpet_core_version`.
3. Arreglar lo que no compile y pasar `./gradlew test` antes de probar en el juego.
4. Un admin añade la rama nueva a los entornos `release` y `discord`, con su nombre exacto.

### Port a 26.3: qué cambió

Nombres de Mojang (sin mappings), Java 25, Loom sin remapeo. Trampas que conviene recordar:

- **Botones del ratón y teclas** cambiaron de número. Usar siempre `MouseButtons428` e `InputConstants.KEY_*`, nunca números sueltos.
- **Pantallas:** `extractRenderState` en vez de `render`; la pantalla abierta está en `minecraft.gui`.
- **3D:** cajas y rutas con `Gizmos` (`PerimeterGuide`, `ChestGuide`).
- **Mundos:** regiones en `dimensions/<ns>/<dim>/region`; la paleta de chunks son strings.
- **Lo `static` del servidor** sobrevive al cambiar de mundo en un jugador: vaciarlo en `SERVER_STOPPED`.

### Port a 26.4: qué cambió

- **Render sin ratón:** `extractRenderState(g)`, `extractBackground(g)`, `extractWidgetRenderState(g)`… ya no reciben `mouseX, mouseY, delta`; se leen de `g.mouseX()`, `g.mouseY()`, `g.partialTicks()`.
- **Widgets:** `visible` es protegido: `isVisible()` / `setVisible(...)`.
- **Texturas:** sin `DynamicTexture`; `TextureResources.from2dImage` + `ExternalTextureProvider`, y la textura se cierra a mano (`MapTileLayer`). Los blits usan `GuiPipeline.TEXTURED`.
- **Comandos:** `SharedSuggestionProvider` pasa a `SuggestionContext`; `Commands` ya no da el dispatcher y copia el árbol al construirse, así que los parches al árbol van en `CommandsMixin`. Para ejecutar: `performPrefixedCommand` con `withCallback`.
- **Registro de comandos:** Fabric rechaza al registrar (y el mundo no carga, con "datos corruptos") todo lo que no sea de vanilla:
  - `requires(...)`: `CommandHelper.requireCondition(() -> regla)` de Carpet para reglas, `Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS)` para op, `CommandHelper.andRequirements` para las dos. Nada de lambdas propias.
  - Argumentos: `IntegerArgument.integer`, `StringArgument.word`/`greedyString`, `BooleanArgument.bool` en vez de los `*ArgumentType` de Brigadier (los `get*` de Brigadier siguen valiendo).
  - `suggests(...)`: envolver con `Sugerencias428.servidor(...)`.
- **Biomas por bloque:** `getBiome(x, y, z)` va en coordenadas de bloque y en disco cada sección guarda 16³ biomas (los chunks sin convertir aún traen 4³; `MapPainter` lee los dos).
- **Slots** piden su `Slot.Section`; el muñeco del inventario está en `EntityPortraitWidget`.

## Releases

Las publican los admins y quien tenga rol `maintain`. Nadie crea tags `v*` ni sube jars a mano: lo hace el workflow **Release**.

Todo se hace desde GitHub, con la rama de la serie (`26.4`):

1. **Actions > Bump the version > Run workflow:** elegir `patch` (arreglos), `minor` (novedades) o `major` (cambios incompatibles). Abre una PR que sube `mod_version`.
2. En esa PR, pulsar **Approve workflows to run**, porque GitHub no lanza solo el CI en las PR de su bot. Fusionarla cuando pase.
3. **Actions > Release > Run workflow.** No pide aprobación.
4. Subir a Modrinth el jar de la release.

**Release** comprueba la versión, compila, pasa los tests, crea la tag (`v1.3.0+26.4.1`) y publica la release con el jar (`carpet428-<mod>+<minecraft>.jar`). Al terminar, la anuncia en Discord con las notas completas y el enlace al jar.

Las notas salen de los títulos de las PR desde la última release publicada: `feat:` va a Novedades y `fix:` a Arreglos. `docs:`, `chore:`, `refactor:`, `test:`, `ci:`, `build:` y `style:` no salen. Esos títulos los leen los jugadores.

**Si falla:**

- En `check` o `build`: no se ha creado nada. Arreglarlo con una PR y lanzarlo otra vez.
- En `publish`: **Re-run failed jobs**. Reutiliza la tag y rehace el borrador.
- En `announce`: la release ya está publicada y solo falta el anuncio. Leer el final del log y borrar a mano en Discord los mensajes que indique, para que no salgan duplicados. Si el job se detuvo a medias, mirar también el canal. Después, **Re-run failed jobs** repite solo ese job.

**Si sale mal una versión ya publicada**, publicar otra con un número mayor. El jar no se puede cambiar. Si es peligrosa, borrar la release entera; su tag no se puede volver a usar.

Ramas con las mismas funciones comparten número de mod; solo cambia lo que va tras el `+`. Por eso, **Release** no repite el número de la última release de la rama si desde entonces hay cambios que salgan en las notas: antes hay que pasar por **Bump the version**.

### Configuración inicial

La hace una vez un admin de la organización y del repo:

1. **Settings > Actions > General > Workflow permissions:** solo lectura, y marcar **Allow GitHub Actions to create and approve pull requests** para que **Bump the version** pueda abrir su PR.
2. **Settings > General > Releases:** activar **Enable release immutability**.
3. Ruleset `default`: activar **Require review from Code Owners**, con 0 aprobaciones. `.github/CODEOWNERS` tiene que estar en cada rama protegida.
4. GitHub App solo para este repo, sin webhook y con un único permiso, **Contents: Read and write**. No compartirla con `428-pack`.
5. Entorno `release`, sin revisores y limitado a la rama exacta `26.4`. Lleva la variable `RELEASE_APP_ID` y el secreto `RELEASE_APP_PRIVATE_KEY`. Nunca usar un patrón como `26.*`: alguien podría crear una rama con el workflow cambiado y usar la clave.
6. Ruleset `Protect release tags`, que cubre todas las tags: añadir la App a las excepciones. Cuando funcione la primera release, quitar **Repository admin**.
7. Webhook en el canal de Discord de las releases, distinto del de `428-pack` (**Editar canal > Integraciones > Webhooks**). Los anuncios salen con su nombre y su imagen.
8. Entorno `discord`, sin revisores y limitado a la rama exacta `26.4`, también sin patrones. Lleva la URL del webhook en el secreto `DISCORD_WEBHOOK_URL`. Esa URL permite publicar en el canal: no escribirla en ninguna issue, PR ni commit. Para cambiar de webhook, cambiar el secreto.

## Compilar y probar

```powershell
./gradlew build
```

- Java 25. Tests con `./gradlew test`. El CI compila cada PR.
- Probar en el perfil «428 - 26.4» de Modrinth (mundo «Testing»).

## Convenciones

- Commits en español: `feat:`, `fix:`, `docs:`, `chore:`, `refactor:`.
- Lo que no se puede usar se oculta, no se pone en gris.
- Todas las pantallas del menú usan `computeStandardPanel()` para tener el mismo tamaño.
- Las reglas heredadas del proyecto original mantienen sus valores por defecto.
- Reglas: todas llevan la categoría `428`, pero se reparten en dos clases. Las que activan o configuran piezas del mod (dock, HUD, menús, comandos de herramientas) van en `Settings428`; las que cambian el comportamiento de Minecraft van en `Carpet428Settings`. `SettingsSplitTest` comprueba el reparto. La subcarpeta de `/rules` se elige en `FOLDERS_428` (`CarpetRulesScreen`); sin entrada, la regla cae en «Otras». No renombres reglas: `carpet.conf` guarda los valores por nombre.
