# 428 Carpet

Extensión de [Fabric Carpet](https://github.com/gnembon/fabric-carpet) para el servidor **428**. Es un fork de [AeternumCarpet](https://github.com/mjpr-3435/AeternumCarpet) (mjpr-3435, CC0).

> [!WARNING]
> Se publica tal cual, sin garantías: puede tener bugs. Úsalo bajo tu propio riesgo.

## Qué trae

- **Menú 428:** un único punto de entrada a todas las pantallas del mod, con notas, tareas y accesos rápidos.
- **Proyectos y materiales** (`/projects`): `.litematic`, subregiones y lista de materiales con progreso.
- **Perímetros** (`/perimeter`): escaneo de zonas y seguimiento de World Eaters.
- **Finder** (`/find`, `/count`): busca y cuenta ítems en contenedores.
- **Guías** (`/guide`): biblioteca de guías del servidor en español e inglés, editable por los OP.
- **Admin:** `/stats`, `/viewinv`, `/rules` y edición de inventarios de bots.
- **Utilidades:** `/cs`, `/carefulbreak`, `/hat`, `/nether`, `/overworld`, `/end`, `/actions`, `/exploration`.

![Menú 428](docs/images/15_menu428.png)

| Proyectos | Materiales | Perímetros |
| :---: | :---: | :---: |
| ![Proyectos](docs/images/04_projects.png) | ![Materiales](docs/images/05_materials_detail.png) | ![Perímetros](docs/images/03_perimeters.png) |
| **Mapa** | **Guías** | **Buscar** |
| ![Mapa](docs/images/08_exploration_map.png) | ![Guías](docs/images/11_guide_reader.png) | ![Buscar](docs/images/18_finder.png) |
| **Dock de Tab** | **Waypoints** | **Reglas** |
| ![Dock de Tab](docs/images/13_dock_and_motd.png) | ![Waypoints](docs/images/17_waypoints.png) | ![Reglas](docs/images/07_carpet_rules.png) |

Cada función se activa con su regla de Carpet. Las guías de [`docs/guides`](docs/guides) lo explican con detalle.

## Requisitos

- Minecraft **1.21.6**.
- Fabric Loader 0.19.2 o superior, Fabric API y Carpet.
- Java 21.
- El mod va **en el cliente y en el servidor**.

## Compilar

```bash
./gradlew build
```

El jar queda en `build/libs/`.

## Desarrollo

Ramas, versiones, releases y el estado del rediseño: [`docs/desarrollo.md`](docs/desarrollo.md).

## Licencia

CC0-1.0, igual que el proyecto original.
