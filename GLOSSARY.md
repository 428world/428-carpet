# 428 Carpet

Extensión de Carpet para el servidor 428: herramientas de juego, construcción y administración que se usan desde el menú del mod.

## Menú

**Sección**:
Cada entrada del menú del mod, agrupada en JUEGO, CONSTRUCCIÓN o ADMIN · OP.
_Avoid_: pestaña, tab, tile

## Tablero

**Tablero**:
El tablero de Trello del servidor, que cada jugador ve desde su **Sección** del menú. Para cambiarlo hace falta una **Sesión de Trello**; sin ella se ve en solo lectura, con la **Cuenta del servidor**. Hay uno solo, y lo elige un OP.
_Avoid_: Trello, kanban, board

**Sesión de Trello**:
La autorización que da un jugador, con su propia cuenta de Trello, para que su cliente lea y cambie el **Tablero**. Es de cada jugador, se guarda en su PC y no se comparte.
_Avoid_: login, token, cuenta

**Cuenta del servidor**:
La cuenta de Trello de los admins con la que el servidor lee el **Tablero** para quien no tiene **Sesión de Trello**. Su token solo lo tiene el servidor.
_Avoid_: bot, token, sesión

**Vínculo**:
Qué miembro de Trello es cada jugador. Se pone solo cuando el jugador inicia su **Sesión de Trello** y sirve para enseñar su cara y su nick en las **Tarjetas**.
_Avoid_: mapeo, enlace

**Lista**:
Una columna del **Tablero**, que agrupa **Tarjetas** en orden.
_Avoid_: columna

**Tarjeta**:
Un elemento de una **Lista** del **Tablero**, con título, etiquetas, vencimiento, miembros, descripción y checklists.
_Avoid_: card, tarea (eso son las Tareas del MOTD)

## Proyectos

**Proyecto**:
Una construcción del servidor, con sus materiales, sus subregiones y los reclamos de los jugadores.
_Avoid_: lista, esquemático

**Plano compartido**:
Un `.litematic` colocado en el mundo que los jugadores comparten por Syncmatica.
_Avoid_: placement, syncmatic

**Emparejamiento**:
La relación entre un **Proyecto** y su **Plano compartido**, por la que los cambios de uno llegan al otro.
_Avoid_: enlace, link, vínculo

## Mapa

**Mapa**:
El terreno que un jugador ve en la **Sección** del mapa de exploración. Cada mundo de cada servidor tiene el suyo, y nunca se mezclan.
_Avoid_: minimapa, caché

**Identidad del servidor**:
Lo que distingue a un servidor de los demás aunque se entre a todos por la misma dirección, como detrás de un proxy.
_Avoid_: dirección, IP, nombre del servidor

## Favoritos

**Favoritos**:
Lo que un jugador marca para tenerlo a mano: los waypoints fijados en el dock, las reglas favoritas y los paquetes de acciones favoritos. Son de cada servidor, según su **Identidad del servidor**, o de cada mundo en un jugador, y se conservan en una temporada nueva.
_Avoid_: marcadores, pines
