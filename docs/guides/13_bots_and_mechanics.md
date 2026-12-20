# Bots Persistentes y Mecánicas Técnicas

Guía de referencia de todas las reglas técnicas de servidor, persistencia de bots, fixes de shulkers, protección contra crashes y mecánicas QoL configurables en **428 Carpet**.

---

## 1. Bots / Fake Players

| Regla | Default | Opciones | Comportamiento |
| --- | --- | --- | --- |
| `reloadFakePlayers` | `true` | `true`, `false` | Guarda los fake players de Carpet activos y los **respawnea automáticamente** reanudando sus acciones **20 ticks** tras iniciar el servidor. |
| `editBotInventory` | `true` | `true`, `false` | Permite abrir y editar inventario, armadura y manos de bots haciendo clic derecho sobre ellos. |

---

## 2. Almacenamiento, Shulkers y Acceso Rápido

| Regla | Default | Opciones | Comportamiento |
| --- | --- | --- | --- |
| `aeStackableShulkersFixes` | `false` | `true`, `false` | Fixes complementarios para `stackableShulkerBoxes` de Carpet: los hoppers mueven shulkers de **1 en 1** sin apilarlas y los comparadores mantienen señal no-apilable cuando ningún slot tiene `count > 1`. |

---

## 3. Minado, Portales y Redstone Técnica

| Regla | Default | Opciones | Comportamiento |
| --- | --- | --- | --- |
| `instamineDeepslate` | `false` | `true`, `false` | Permite minar deepslate instantáneamente con pico de netherite **Eficiencia V** y **Prisa II+**. |

---

## 4. Estabilidad, Mobs y Mundo

| Regla | Default | Opciones | Comportamiento |
| --- | --- | --- | --- |
| `updateSuppressionCrashFix` | `"false"` | `"false"`, `"true"`, `"silence"` | Evita que los crashes por *update suppression* tumben el servidor (`silence` además suprime el log/aviso). |
| `allowUnlimitedPlayerSpeed` | `false` | `true`, `false` | Desactiva la comprobación vanilla *moved too quickly* del servidor. |
| `naturalIceFormation` | `true` | `true`, `false` | Controla si el agua se congela de forma natural. |
| `phantomSpawning` | `"vanilla"` | `"vanilla"`, `"mobcap"`, `"disable"` | Controla el spawn de phantoms (`mobcap` los sujeta al mobcap, `disable` los desactiva). |
| `endermanGriefing` | `"vanilla"` | `"vanilla"`, `"farm_only"`, `"disable"` | Controla el griefing de endermen (`farm_only`: no colocan bloques y solo recogen cultivos de granja). |

---

## 5. Recetas

| Regla | Default | Opciones | Comportamiento |
| --- | --- | --- | --- |
| `unlockAllRecipes` | `false` | `true`, `false` | Da **todas las recetas** a los jugadores conectados al activarla, a cada jugador al entrar y a todos tras un `/reload`. Los bots quedan fuera. Al desactivarla, cada uno conserva las suyas. |
