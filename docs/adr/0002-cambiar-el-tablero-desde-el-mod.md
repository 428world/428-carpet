# Cada jugador cambia el Tablero con su propia Sesión de Trello

> Sustituida por la [ADR 0003](0003-el-servidor-lee-y-cambia-el-tablero.md): el servidor leía y cambiaba el Tablero con la Cuenta del servidor. Recuperada por la [ADR 0004](0004-sesion-por-jugador-y-solo-lectura-por-el-servidor.md) para quien inicia sesión; a los demás se lo enseña el servidor en solo lectura.

Desde el mod se puede cambiar el **Tablero**, no solo verlo: arrastrar tarjetas entre Listas o dentro de una, poner y quitar etiquetas y miembros, poner, cambiar o quitar el vencimiento, marcarlo como completado, crear checklists, marcar y añadir sus elementos, cambiar el título y la descripción, comentar, archivar y crear tarjetas. Como en Trello, se hace con gestos (arrastrar, clic derecho sobre una tarjeta) y con desplegables en la tarjeta abierta. Cada cambio lo manda el cliente del jugador directamente a la API de Trello con su **Sesión de Trello**, así que en Trello queda hecho por su cuenta y Trello decide si puede hacerlo. El servidor no interviene ni se entera.

## Considered Options

- **Un token con escritura en el servidor que haga los cambios por todos**: descartado por lo mismo que en la ADR 0001, y además todos los cambios quedarían a nombre de una sola cuenta.
- **Pedir el permiso de escritura en un segundo paso, solo a quien lo quiera**: descartado. Serían dos tokens por jugador y dos flujos de inicio de sesión. Un único token de lectura y escritura es más simple, y quien no quiera cambiar nada simplemente no lo hace.

## Consequences

- El token se pide con `scope=read,write`. Si alguien saca el token del PC del jugador, ahora puede cambiar sus tableros, no solo leerlos. Por eso sigue sin salir nunca del cliente, va en la cabecera `Authorization` y no en la URL, y "Cerrar sesión" lo anula en Trello.
- Los tokens de antes de este cambio son de solo lectura. El cliente apunta en `trello.json` qué sesiones se iniciaron con escritura. Las demás siguen viendo el Tablero, y la tarjeta ofrece "Permitir cambios", que vuelve a iniciar sesión. El token viejo se anula en Trello al guardar el nuevo.
- Los cambios se ven al momento en la copia del cliente. Se mandan a Trello de uno en uno y en orden, y después se vuelve a leer el Tablero, así que lo que Trello rechace se deshace solo. Mientras quedan cambios en cola no se aplica ninguna lectura, para que no pise los que aún no han llegado.
- Los ids que van en la ruta de la API se comprueban (solo letras y números) para que un id raro no pueda apuntar a otra ruta con el token del jugador.
- Al soltar una tarjeta entre otras dos se le da la posición de Trello que queda a mitad entre las dos (`pos`), igual que hace Trello. Así solo cambia esa tarjeta y no hay que renumerar la Lista.
- Archivar no borra: la tarjeta se puede devolver desde Trello. El mod no borra nada.
- El título, la descripción, los comentarios y los elementos nuevos se escriben en el sitio, dentro de la tarjeta abierta, en cajas de varias líneas, como en Trello. La descripción y los comentarios guardan sus saltos de línea; se guardan con Ctrl+Enter y Esc cancela.
