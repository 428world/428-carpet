# Stats Admin (`/stats`)

Panel integral para administrar el registro de jugadores y bots, detectar y reparar archivos corruptos de jugador, gestionar scoreboards en caliente (incluyendo trackers custom y áreas por contorno) y exponer estadísticas en JSON por RCON.

| Registro de Jugadores | Scoreboards y Rankings |
| --- | --- |
| ![Stats Registro](../images/01_stats_registry.png) | ![Stats Scoreboards](../images/02_stats_scoreboards.png) |

---

## 1. Requisitos, Reglas y Permisos

| Elemento | Valor |
| --- | --- |
| **Regla Carpet** | `commandStats` (`false` por defecto) |
| **Comando principal (UI)** | `/stats` — Requiere **OP nivel 2** y ejecutarse desde el cliente. |
| **Comando para jugadores** | `/stats scoreboard <categoría> <stat>` y `/stats scoreboard hide` — Disponible para **todos los jugadores** cuando `commandStats=true`. |
| **API RCON (JSON)** | `/stats api ...` — Requiere **OP nivel 2** (ideal para bots de Discord o consola). |

---

## 2. Pestaña: Registro

### Clasificación y Filtros
En la barra lateral izquierda puedes filtrar por:
- **Tipo:** `Todos`, `Humans`, `Bots`, `Unknown`.
- **Estado:** `Online`, `Offline`, `Con nombre`, `Sin nombre`, `Anomalías`.

En la cabecera derecha puedes cambiar el criterio de ordenamiento: `Nombre`, `Sin nombre`, `Tipo`, `Online/Offline`, `Anomalías`, `Ender + Inv`, `Minados`, `Crafteados`, `Horas jugadas`.

### Resúmenes Cacheados
Cada tarjeta muestra métricas rápidas:
- `E:` Slots ocupados en Ender Chest (sobre 27).
- `I:` Slots ocupados en Inventario + armadura.
- `T:` Tiempo jugado.
- `M:` Bloques minados.
- `C:` Ítems crafteados.

### Detalle de Jugador y Migración
Haz clic en cualquier tarjeta para abrir su vista detallada:
- Estadísticas completas traducidas y formateadas.
- Inventario, armadura y Ender Chest con tooltips.
- Acceso directo al editor `/viewinv` (si está habilitado).
- Última posición registrada (`TP última pos.`) y clasificación manual (`HUMAN` / `BOT` / `UNKNOWN`).
- **Subpestaña `Migrar`:** migra cuentas entre `Premium (v4)` y `No Premium (v3)` por nick, con comprobación previa, comparativa `A vs B`, fusión/conservación de `data`/`stats`/`adv` y respaldo automático en `world/migrationbackup/`.

### Detección y Subsanación de Anomalías
- **Consultar online / Mojang:** Resuelve nombres de UUIDs sin nombre consultando a Mojang.
- **Re-escanear:** Vuelve a analizar los archivos del mundo (`playerdata`, `stats`, `advancements`).
- **Subsanar anomalías / Subsanar todo:**
  - Restaura `.dat_old` si falta el archivo `.dat`.
  - Crea `stats` y `advancements` vacíos si existe `.dat`.
  - No inventa inventarios ni `.dat` desde cero.
  - Omite jugadores o bots que estén conectados en ese momento.

---

## 3. Pestaña: Scoreboards

### Gestión en Caliente
- **+ Nueva scoreboard:** Crea objetivos usando:
  - Stats vanilla de Minecraft (`mined`, `used`, `crafted`, `broken`, `picked_up`, `dropped`, `killed`, `killed_by`, `custom`).
  - **Trackers custom:** `carpet428:dig_all` (todo lo picado) y `carpet428:placed_blocks` (bloques colocados).
  - **Scoreboards por área:**
    - `Rectángulo`: delimitado por dos esquinas.
    - `Custom`: delimitado por contorno cerrado (hasta **1,000,000 de bloques**), evaluado por la posición del bloque.
- **Filtros de tabla:** `Todos`, `Humans`, `Bots`, `Ambos`, `Unknown`.
- **Ordenamiento:** `Score ↓`, `Score ↑`, `Nombre`, `Tipo`.
- **Edición y visualización:** Puedes editar puntajes inline, asignar múltiples display slots a la vez (`SIDEBAR`, `LIST`, `BELOW_NAME`), configurar `Cálculo de Total` (`Total: ON/OFF` + `Incluir: Humans / Bots / Unknown`), asignar alias de chat y filtrar objetivos `428-*` (`428-*: OFF/ON`).
- **Sidebar vanilla en vivo:** La sidebar de Minecraft filtra automáticamente las entradas excluidas según `Humans / Bots / Unknown` (sin borrar sus puntajes reales de `scoreboard.dat`) y muestra la fila virtual `Total` actualizada en tiempo real cuando `Total: ON` está activo.

---

## 4. Pestaña: Consulta

Buscador por nick para identificar entradas antiguas sin nombre en el registro:
- Consulta en paralelo la UUID **Online · Mojang (v4)** y calcula la **Offline · No Premium (v3)** (`OfflinePlayer:<nick>`, sensible a mayúsculas).
- Cruza ambas UUIDs contra `PlayerRegistryStore` mostrando si existen en el registro, su nick actual, tipo y archivos (`data`, `stats`, `adv`).
- Si la entrada existe en el registro, permite **Asignar** el nick, **Borrar** registro y archivos (con doble confirmación y bloqueo si está conectado) o abrir su **Detalle**.

---

## 5. Comandos Rápidos y API JSON

### Para todos los jugadores
```text
/stats scoreboard <categoría> <stat>
/stats scoreboard hide
```
- **Categorías válidas:** `mined`, `used`, `crafted`, `broken`, `picked_up`, `dropped`, `killed`, `killed_by`, `custom`.
- Crea o sincroniza scoreboards con prefijo `428-*` filtrando únicamente a jugadores clasificados como `HUMAN`, y los muestra en el sidebar.
- El prefijo `428-` está reservado para estos objetivos. Los que crearon versiones anteriores con otro prefijo se convierten solos al arrancar el servidor, con sus puntuaciones y su configuración.

### API JSON por RCON (OP nivel 2)
```text
/stats api list [include_generated]
/stats api get <objective> [page] [page_size]
/stats api stat <categoría> <stat> [page] [page_size]
```
- `page`: entero `>= 1` (default `1`).
- `page_size`: entero entre `1` y `25` (default `15`).
- `include_generated`: `true` para incluir los objetivos automáticos `428-*` (default `false`). En la respuesta llevan `"generated": true`.
- Devuelve JSON estructurado para integraciones externas.

---

## 6. Integración con el bot de Discord

La clasificación de jugadores y la API `/stats api` están diseñadas para trabajar junto con **el bot de Discord** (`Commands/scoreboard.py`):

- **Rankings en Discord por RCON:** el bot de Discord ejecuta `stats api list true`, `stats api get` y `stats api stat` sobre RCON para publicar tablas paginadas (15 entradas por página) directamente en Discord.
- **Filtrado de Bots:** Clasificar correctamente cada UUID como `HUMAN`, `BOT` o `UNKNOWN` en `/stats` evita que los *fake players* de Carpet ensucien los rankings de Discord y los scoreboards `428-*`.
