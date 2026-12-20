# Cada servidor se identifica con un secreto aleatorio guardado en su config

El cliente guarda un **Mapa** por cada mundo de cada servidor. Para saber cuál toca, el servidor genera en su primer arranque un secreto aleatorio, lo guarda en `serverIdentitySecret` de `config/carpet428.json` y manda al cliente dos ids calculados con él: la **Identidad del servidor**.

- **Id del servidor**: un HMAC-SHA256 de un texto fijo con el secreto como clave. Distingue a un servidor de otro.
- **Id del mapa**: un HMAC-SHA256 de la semilla con la misma clave. Cambia si el servidor empieza un mundo con otra semilla.

## Por qué

Detrás de un proxy se entra a todos los servidores por la misma dirección, y el cliente mezclaba su terreno en un solo Mapa. La mezcla se guardaba en disco y no se arreglaba sola. Minecraft 26.4 no manda al cliente la semilla ni su hash, así que el cliente no puede distinguir los servidores sin ayuda.

## Considered Options

- **La dirección**: descartado. Es la misma para todos los servidores de un proxy, y el mismo servidor tiene varias si también se entra por su IP.
- **Un id dentro de la carpeta del mundo**, como hace Xaero's World Map en su modo Server: descartado. Un servidor espejo se suele hacer copiando solo la carpeta del mundo, y se llevaría el id del original. Los dos compartirían Mapa aunque lo construido en cada uno sea distinto. En la config, que es de cada servidor, eso no pasa.
- **Mandar la semilla o un hash suyo**: descartado. Serviría para buscar estructuras. Un hash sin clave, o con una sal que también se manda, permite probar semillas sin conexión hasta dar con la buena.

## Consequences

- El secreto no sale del servidor ni se escribe en los logs. Sin él, los ids no sirven para comprobar una semilla.
- Si el secreto cambia, todos los jugadores empiezan con un Mapa vacío. Por eso, si la config existe pero no se puede leer, el servidor no genera otro ni escribe en el archivo, y en esa sesión no manda identidad. Tampoco usa un secreto que no haya podido guardar.
- Un servidor copiado con su config y con la misma semilla comparte Mapa con el original hasta que se borre el secreto de la copia. Lo explica la guía del mapa.
- Los ids van en un paquete de la fase de configuración, antes de que lleguen chunks. Cambiar de servidor en un proxy vuelve a pasar por esa fase sin que haya una desconexión, así que es ahí donde el cliente olvida la identidad anterior.
- Solo se manda a los clientes que entienden el paquete. Un cliente anterior entra igual que antes, y un cliente nuevo en un servidor que no manda identidad usa la dirección y el spawn del mundo para el Mapa, y solo la dirección para los favoritos.
- El cliente trata los ids como texto de fuera: tienen una longitud máxima y la carpeta del Mapa sale siempre de un hash suyo, nunca del propio texto.
- Los ids no se pueden comprobar. Quien tenga los de otro servidor (le llegan a cualquier cliente que entre en él) puede mandarlos desde el suyo, y lo que exploren allí los jugadores de los dos acabaría en su Mapa local del otro, con los mismos favoritos. No le llega nada del cliente. Se acepta: ligar el Mapa a la dirección rompería que el mismo servidor tenga el mismo Mapa por el proxy y por su IP.
