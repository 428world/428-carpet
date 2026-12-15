# 428 Carpet

Extensión de Carpet para el servidor 428: herramientas de juego, construcción y administración que se usan desde el menú del mod.

## Menú

**Sección**:
Cada entrada del menú del mod, agrupada en JUEGO, CONSTRUCCIÓN o ADMIN · OP.
_Avoid_: pestaña, tab, tile

## Tablero

**Tablero**:
El tablero de Trello del servidor, que cada jugador ve y cambia desde su **Sección** del menú. El servidor lo lee y lo cambia con la **Cuenta del servidor**. Hay uno solo, y lo elige un OP.
_Avoid_: Trello, kanban, board

**Cuenta del servidor**:
La cuenta de Trello de los admins con la que el servidor lee y cambia el **Tablero** por todos. Su token solo lo tiene el servidor.
_Avoid_: bot, token, sesión

**Vínculo**:
Qué miembro de Trello es cada jugador. Lo pone un OP desde el juego y sirve para asignar **Tarjetas**.
_Avoid_: mapeo, enlace

**Lista**:
Una columna del **Tablero**, que agrupa **Tarjetas** en orden.
_Avoid_: columna

**Tarjeta**:
Un elemento de una **Lista** del **Tablero**, con título, etiquetas, vencimiento, miembros, descripción y checklists.
_Avoid_: card, tarea (eso son las Tareas del MOTD)
