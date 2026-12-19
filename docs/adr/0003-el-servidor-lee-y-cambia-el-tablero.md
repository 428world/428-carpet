# El servidor lee y cambia el Tablero con la Cuenta del servidor

> Sustituida por la [ADR 0004](0004-sesion-por-jugador-y-solo-lectura-por-el-servidor.md): cada jugador cambia el Tablero con su Sesión de Trello y el servidor solo lo lee para quien no la tiene.

Sustituye a las ADR 0001 y 0002. Ya no hay Sesión de Trello por jugador: el servidor guarda el token de una cuenta de Trello de los admins (la **Cuenta del servidor**), lee el **Tablero** y hace los cambios por todos. Quien entra al servidor ve y cambia el Tablero sin tener cuenta de Trello ni iniciar sesión. Para poder asignar Tarjetas, un OP vincula desde el juego cada jugador con su miembro de Trello (**Vínculo**).

## Por qué

Con la Sesión de Trello cada jugador tenía que tener cuenta, que un admin le invitara al tablero y que iniciara sesión desde el juego. Para un servidor privado eso es más fricción que protección: el acceso ya lo da entrar al servidor.

## Considered Options

- **Seguir con una Sesión de Trello por jugador (ADR 0001 y 0002)**: descartado por lo de arriba.
- **Los dos sistemas a la vez**: descartado. Dos caminos para leer y para cambiar duplican el código y las pruebas.

## Consequences

- El token va en `trelloToken` de `config/carpet428.json` del servidor, junto a `trelloApiKey`. Lo pone a mano un admin y nunca sale del servidor: ni a los clientes ni a los logs. Conviene que sea de una cuenta creada solo para esto y que solo sea miembro de este tablero, para que si alguien lo saca solo pueda tocar ese tablero.
- En Trello todos los cambios quedan hechos por la Cuenta del servidor. Los comentarios llevan delante el nick del jugador (`[nick] texto`), y el mod los enseña como suyos. Cada cambio se apunta en el log del servidor con el nick.
- Quién puede cambiar el Tablero lo decide la regla `tableroCambios` (`all`, `op` u `off`), no Trello.
- El cliente ya no habla con Trello. Pide el Tablero al servidor, que lo lee como mucho una vez cada 5 s aunque lo pidan muchos jugadores, y se lo manda comprimido. Con la Sección abierta, cada cliente lo vuelve a pedir cada 10 s. Los cambios se mandan al servidor, que los aplica en Trello de uno en uno y en orden. El cliente sigue enseñándolos al momento y relee después, así que lo que Trello rechace se deshace solo.
- El servidor no se fía del cliente: rehace cada cambio a partir de los ids y comprueba que la Tarjeta, la Lista, la checklist, el elemento, la etiqueta o el miembro son de este Tablero. Así nadie puede usar el token para tocar otro tablero.
- Los Vínculos se guardan en `config/carpet428/tablero-vinculos.json` (UUID, nick y id de miembro de Trello). Un jugador sin Vínculo puede ver y cambiar el Tablero, pero no "Unirse" a una Tarjeta.
- Con el servidor apagado el Tablero no se ve desde el juego; sí desde la web de Trello.
- Desaparecen el inicio de sesión, `config/carpet428/trello.json` del cliente y "Permitir cambios". Los tokens que los jugadores ya dieron siguen válidos en Trello hasta que los revoquen desde su cuenta.
