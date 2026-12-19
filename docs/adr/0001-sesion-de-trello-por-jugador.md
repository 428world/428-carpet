# Cada jugador lee Trello con su propia Sesión de Trello

> Sustituida por la [ADR 0003](0003-el-servidor-lee-y-cambia-el-tablero.md): el servidor leía y cambiaba el Tablero con la Cuenta del servidor. Recuperada por la [ADR 0004](0004-sesion-por-jugador-y-solo-lectura-por-el-servidor.md) para quien inicia sesión; a los demás se lo enseña el servidor en solo lectura.

El **Tablero** es privado. Decidimos que cada jugador inicia sesión con su cuenta de Trello y que su token se guarda solo en su cliente. Es el cliente el que lee Trello, así que quién ve el Tablero lo decide el acceso que dé Trello. El servidor guarda únicamente qué tablero mostrar, nunca tokens ni credenciales.

## Considered Options

- **Un token compartido en el servidor, que manda el contenido a todos**: descartado. Lo verían todos los jugadores, aunque no tengan acceso en Trello, y el servidor tendría que custodiar un secreto.
- **El servidor reparte un token de solo lectura a los clientes**: descartado. Cualquiera con el mod podría extraerlo y leer todos los tableros de esa cuenta.

## Consequences

- El token queda en texto plano en el PC del jugador. Se pidió con permiso de solo lectura y sin caducidad (desde la ADR 0002, de lectura y escritura), así que solo deja de valer cuando el jugador pulsa "Cerrar sesión" (que lo anula en Trello) o lo revoca desde su cuenta.
- El inicio de sesión captura el token con un servidor local en `http://localhost:42800/callback`, que es el origen permitido de la API key de 428 Carpet. Si el puerto está ocupado o no llega nada en 2 minutos, el jugador pega el token a mano. El prototipo `prototype/trello-login` validó la captura, la lectura del Tablero y la anulación.
- La API key (pública, no es un secreto) no está en el repo: un admin la pone a mano en `trelloApiKey` de `config/carpet428.json` del servidor, y el servidor se la manda a los clientes junto al id del Tablero. Así el Power-Up es de quien la configure y cada servidor usa la suya. El token de cada jugador se guarda en su `config/carpet428/trello.json`, indexado por la API key.
