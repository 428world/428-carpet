# Mapa de Exploración (`/exploration`)

Mapa interactivo **1 píxel por bloque** gestionado por el servidor para visualizar el terreno generado, controlar qué áreas pueden explorar o generar los jugadores y ejecutar pregeneración de chunks.

![Mapa de Exploración](../images/08_exploration_map.png)

---

## 1. Requisitos, Reglas Configurables y Permisos

| Regla | Default | Valores | Descripción |
| --- | --- | --- | --- |
| `explorationManager` | `true` | `true`, `false` | Habilita el comando `/exploration` y el mapa. **Mientras está en `true`, no aplica restricciones de exploración.** |
| `allowPlayerExploration` | `true` | `true`, `false` | Cuando está en `false` (y `explorationManager=false`), restringe la exploración/generación de chunks a las áreas configuradas. |

- `/exploration map`: Abre el mapa visual (requiere `explorationManager=true`).
- `/exploration pregen ...`: Requiere **OP nivel 2**.

---

## 2. Controles del Mapa (`/exploration map`)

### Navegación en el Canvas
- **Arrastrar clic izquierdo:** Mover el mapa.
- **Rueda del mouse:** Hacer zoom.
- **Clic derecho + arrastrar:** Marca un área y elige qué crear con ella (zona de exploración, perímetro o almacén), según tus permisos.
- **Clic derecho → Waypoint:** Pone un waypoint en ese punto de la dimensión que estás viendo. Lo puede hacer cualquier jugador si la regla `commandWaypoints` está activa. Si dejas la altura vacía, queda sobre el suelo.
- **Espacio:** Centrar el mapa en tu posición actual.
- **Cabecera superior:** Muestra la dimensión actual, el **MSPT** del servidor en tiempo real, tiles pendientes (`Cargando N`), coordenadas de bloque, chunk, región `.mca` y nivel de zoom.

### Barra Inferior (Configurable)
- **`Dim: Overworld / Nether / End`:** Cambia la dimensión visualizada.
- **`Chunks`:** Muestra u oculta la cuadrícula de chunks (**16×16** bloques).
- **`Regiones`:** Muestra u oculta la cuadrícula de regiones (**.mca 512×512** bloques).
- **`Req: N`:** Ajusta el máximo de tiles solicitados simultáneamente al servidor.
- **`Limpiar vista` / `Limpiar todo`:** Recarga los tiles visibles o limpia la caché de tiles del mapa en esa dimensión.

---

## 3. Pregeneración de Chunks (`/exploration pregen`)

Permite pregenerar las áreas seleccionadas en segundo plano controlando el impacto en el rendimiento:

```text
/exploration pregen start
/exploration pregen pause
/exploration pregen stop
/exploration pregen speed <chunks_por_minuto>
/exploration pregen status
```

- **`chunks_per_minute`:** Entero configurable entre **`1`** y **`1200`** chunks por minuto.
- **`stop`:** Detiene la pregeneración y descarta el progreso pendiente.
- **`status`:** Muestra el estado actual, velocidad y avance.

---

## 4. Un Mapa por servidor

El mapa que ves se guarda en tu PC (`.minecraft/carpet428/map-cache`). Cada servidor tiene el suyo, también cuando se entra a varios por la misma dirección, como detrás de un proxy Velocity. Al pasar de uno a otro el mapa cambia solo.

| Dónde juegas | Qué distingue un mapa de otro |
| --- | --- |
| Servidor con una versión de 428 Carpet que manda su identidad | El servidor y la semilla del mundo. Da igual por qué dirección entres. |
| Servidor sin el mod o con una versión anterior | La dirección con la que entras y el spawn del mundo. |
| Un jugador, también si abres el mundo a LAN | La carpeta del mundo y su semilla. |
| Invitado en un mundo abierto a LAN | Lo mismo que en un servidor: la identidad que manda el anfitrión si tiene el mod. Da igual que cambie el puerto. |

- Cambiar de dimensión no cambia de mapa: el Overworld, el Nether y el End de un mundo van juntos.
- Si el servidor empieza una temporada con otra semilla, el mapa empieza vacío. En un jugador pasa lo mismo si borras un mundo y creas otro en la misma carpeta con otra semilla. Si esa semilla ya se había usado antes, vuelve el mapa de entonces.
- En un servidor que no manda su identidad cuenta el spawn que tenía al entrar. Si alguien lo mueve mientras juegas, el mapa no cambia, pero la próxima vez que entres empieza uno nuevo. Dos mundos con la misma dirección y el mismo spawn comparten mapa.
- Cuando ese servidor se actualiza y empieza a mandar su identidad, conserva el mapa que tenías de él, siempre que entres por la misma dirección, no haya cambiado el spawn y aún no tengas un mapa suyo con identidad. Si ya lo tenías (por ejemplo, porque arrancó un tiempo sin identidad), se queda con ese, y lo explorado mientras no la mandaba no aparece.
- **El mapa que ya tenías** de una dirección, guardado con una versión anterior, se lo queda el primer servidor al que entres por ella, mande o no su identidad. Los demás empiezan vacíos. Si ese mapa ya mezclaba terreno de varios servidores, sigue mezclado. En un jugador, cada mundo se queda con el que tenía guardado por su carpeta la primera vez que entras en él.

### Waypoints fijados y favoritos

Los waypoints fijados en el dock, las reglas favoritas y los paquetes favoritos también son de cada servidor y, en un jugador, de cada mundo.

- La primera vez empiezan como copia de los que tenías para esa dirección o, en un jugador, de los que compartían todos tus mundos. Después, cambiar los de un sitio no cambia los de otro.
- Una temporada nueva con otra semilla los conserva.
- En un servidor que no manda su identidad van por dirección, como antes.

### Para admins: la identidad del servidor

El servidor genera su identidad en el primer arranque y la guarda en `serverIdentitySecret`, dentro de `config/carpet428.json`. No hay que configurar nada.

- **Consérvala** al actualizar el mod o al mover el servidor de máquina. Si cambia, todos los jugadores empiezan con un mapa vacío y sus favoritos se vuelven a copiar de los de la dirección.
- **Antes de volver a una versión anterior** del mod, guarda una copia de `serverIdentitySecret`. Esas versiones no lo conocen: si guardan la config, lo borran, y al actualizar de nuevo el servidor generaría otro. Si pasa, vuelve a ponerlo a mano antes de arrancar.
- **No la publiques.** Es un secreto: a los clientes solo les llegan dos ids calculados a partir de ella, con los que no se puede averiguar la semilla.
- **Si copias un servidor entero**, la copia tiene la misma identidad que el original. Los dos comparten favoritos, aunque cambies la semilla de la copia, y con la misma semilla también comparten mapa. Para darle una nueva:
  1. Para la copia.
  2. En su `config/carpet428.json`, deja `serverIdentitySecret` vacío (`""`) o borra esa línea. El archivo tiene que seguir siendo un JSON válido.
  3. Arráncala: genera una identidad nueva.
- **Si el archivo no se puede leer** (por ejemplo, por una coma de más), el servidor arranca sin identidad, lo avisa en el log y no escribe en el archivo hasta que lo arregles y reinicies. Así no se pierde la que había.
