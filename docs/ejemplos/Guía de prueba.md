# Guía de prueba

Esta guía sirve para comprobar que el **Markdown** se ve bien en el juego.

## Texto

Texto normal, **negrita**, *cursiva*, ***las dos***, ~~tachado~~ y `código en línea`.
También __negrita con guiones bajos__ y _cursiva con guiones bajos_.

Un enlace: [Fabric](https://fabricmc.net) y uno suelto: https://modrinth.com

Caracteres escapados: \*no es cursiva\* y \`no es código\`.

Una línea muy larga para ver que el texto se parte bien al llegar al borde del lector sin cortarse por la mitad de una palabra ni salirse de la tarjeta, incluso con **negrita en medio** y `código` también.

## Listas

- Primer punto
- Segundo punto
  - Subpunto
    - Sub-subpunto
- Tercer punto

1. Paso uno
2. Paso dos
3. Paso tres

- [ ] Tarea pendiente
- [x] Tarea hecha

## Comandos

Usa `/tick freeze` para congelar el juego.

/carpet spawnChunksSize 0

## Bloque de código

```
/fill ~-5 ~-1 ~-5 ~5 ~-1 ~5 minecraft:stone
/setblock ~ ~ ~ minecraft:redstone_block
/tick step 20
```

## Tabla

| Granja | Ritmo | Estado |
|:--------|:-----:|------:|
| Hierro | 3400/h | Hecha |
| Oro | 12000/h | En obras |
| Slime | 800/h | Pendiente |

## Citas y avisos

> Esto es una cita normal.
> > Y esto una cita dentro de otra.

> [!NOTE]
> Una nota informativa.

> [!TIP]
> Un consejo útil.

> [!IMPORTANT]
> Algo importante.

> [!WARNING]
> Cuidado con esto.

> [!CAUTION]
> Esto puede romper algo.

---

### Título de nivel 3

#### Título de nivel 4

Imagen (sale como texto): ![logo del servidor](logo.png)

\gold Texto en dorado con formato MOTD \reset y vuelta a normal.
