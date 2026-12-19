# Cada jugador cambia el Tablero con su Sesión de Trello y el servidor lo enseña a los demás

Sustituye a la ADR 0003 y recupera las ADR 0001 y 0002 para quien inicia sesión. Quien tiene una **Sesión de Trello** lee y cambia el **Tablero** desde su cliente, con su propia cuenta. Quien no la tiene lo ve igual, porque lo lee el servidor con la **Cuenta del servidor**, pero no puede cambiar nada.

## Por qué

Con la ADR 0003 todos los cambios quedaban en Trello a nombre de una sola cuenta y cualquiera que entrase al servidor podía hacerlos. Con la sesión propia cada cambio lleva el nombre de quien lo hace y es Trello quien decide si puede. Ver el Tablero sigue sin pedir nada.

## Considered Options

- **Solo la Cuenta del servidor (ADR 0003)**: descartado por lo de arriba.
- **Solo la Sesión de Trello (ADR 0001 y 0002)**: descartado. Quien no tiene cuenta o no es miembro del tablero no vería nada.

## Consequences

- El token del jugador se guarda solo en su PC (`config/carpet428/trello.json`) y solo viaja a Trello, nunca al servidor ni a los logs. "Cerrar sesión" lo anula en Trello.
- El servidor manda a los clientes la API key (`trelloApiKey`), que es pública. El Power-Up de esa key necesita `http://localhost:42800` entre sus orígenes permitidos.
- `trelloToken` sigue solo en el servidor y le basta con permiso de lectura. Sin él, el Tablero solo lo ven quienes inician sesión.
- El servidor ya no hace cambios en Trello. Desaparece la regla `tableroCambios`: quien puede cambiar es quien es miembro del tablero en Trello.
- Si la cuenta de un jugador no tiene acceso al tablero, lo ve por el servidor y en solo lectura.
- Los **Vínculos** siguen en el servidor y ahora solo sirven para enseñar la cara y el nick de cada miembro. Ya no los pone un OP: cada jugador queda vinculado al leer el Tablero con su sesión, y el Vínculo se queda aunque la cierre. El id de miembro lo dice su cliente y el servidor no lo puede comprobar sin su token; se acepta porque no da ningún permiso.
- Los comentarios antiguos con `[nick]` delante se siguen enseñando como de ese jugador.
