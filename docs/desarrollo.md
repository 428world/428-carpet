# Desarrollo

## Ramas

- Rama principal: la de la versión de Minecraft del servidor (ahora `26.4`). Es la rama por defecto y donde se desarrolla.
- `feature/…` y `fix/…`: salen de la principal, vuelven por PR y se borran al fusionar.

Las ramas de versión no se pueden borrar ni recibir push forzado (ruleset «Proteger rama principal», que cubre de `26*` a `30*`).

Cuando el servidor cambie de versión, se crea la rama nueva desde la principal y pasa a ser la principal.

## Versión nueva de Minecraft

1. `git switch -c 26.5 26.4`
2. En `gradle.properties`: `minecraft_version`, `loader_version`, `loom_version`, `fabric_api_version`, `carpet_core_version`.
3. Arreglar lo que no compile y pasar `./gradlew test` antes de probar en el juego.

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

1. Subir `mod_version` en `gradle.properties` (el jar sale como `carpet428-<mod>+<minecraft>.jar`).
2. `git tag v2.3.0+26.3 origin/26.3` y `git push origin v2.3.0+26.3`.
3. Release en GitHub con el jar, y el mismo jar a Modrinth.

Ramas con las mismas funciones comparten número de mod; solo cambia lo que va tras el `+`.

## Compilar y probar

```powershell
./gradlew build
```

- Java 25. Tests con `./gradlew test`. El CI compila cada push y cada PR.
- Probar en el perfil «428 - 26.4» de Modrinth (mundo «Testing»).

## Convenciones

- Commits en español: `feat:`, `fix:`, `docs:`, `chore:`, `refactor:`.
- Lo que no se puede usar se oculta, no se pone en gris.
- Todas las pantallas del menú usan `computeStandardPanel()` para tener el mismo tamaño.
- Las reglas heredadas de Aeternum mantienen sus valores por defecto.
- Reglas: las que activan o configuran piezas del mod (dock, HUD, menús, comandos de herramientas) van en `Settings428` (categoría `428`); las que cambian el comportamiento de Minecraft van en `Carpet428Settings` (AECarpet, categoría `CARPET428`). `SettingsSplitTest` comprueba el reparto. No renombres reglas: `carpet.conf` guarda los valores por nombre.
