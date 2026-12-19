# CraftWarDuels
Desarrollado por **CraftWarMC** · Minecraft **1.20 en adelante** (Spigot / Paper) · Java 17+ · Sin dependencias de otros plugins.

## Compilar (GitHub)
1. Sube esta carpeta a un repositorio de GitHub.
2. La pestaña **Actions** ejecuta `Build CraftWarDuels` automáticamente (o ejecútalo con *Run workflow*).
3. Descarga el artefacto `CraftWarDuels` → contiene `CraftWarDuels-1.0.0.jar`.

(Local: `mvn clean package` → `target/CraftWarDuels-1.0.0.jar`.)

## Instalación
1. Copia el `.jar` a `plugins/` y reinicia el servidor.
2. Crea al menos **un kit**, **una arena** y **un NPC** (guías abajo).
3. Edita `config.yml`, `messages.yml` y `menus.yml` a tu gusto y usa `/cwduels reload`.

## Comandos
| Comando | Descripción |
|---|---|
| `/cwduels` | Menú principal |
| `/cwduels leave` | Salir de la cola, cancelar espera o abandonar el duelo |
| `/cwduels accept [jugador]` · `deny [jugador]` | Aceptar / rechazar invitación (también con los botones del chat) |
| `/cwduels duel <jugador>` | Retar directamente a un jugador |
| `/cwduels admin` | Panel administrativo (GUI) |
| `/cwduels npc create [nombre]` | Crea un NPC en tu posición |
| `/cwduels npc remove [id]` | Elimina el NPC (sin id: el más cercano, 5 bloques) |
| `/cwduels npc list` · `setname <id> <nombre>` · `setskin <id> <jugador>` · `settype <id> <tipo>` | Gestión de NPCs |
| `/cwduels arena create <nombre>` | Crea una arena |
| `/cwduels arena setspawn1 <n>` · `setspawn2 <n>` | Spawns de los jugadores |
| `/cwduels arena setpos1 <n>` · `setpos2 <n>` | Esquinas de los límites |
| `/cwduels arena setexit <n>` | Ubicación de salida |
| `/cwduels arena enable <n>` · `disable <n>` · `delete <n>` · `list` | Gestión de arenas |
| `/cwduels kit` | Administrador de kits (GUI) |
| `/cwduels kit create <n>` · `save <n>` · `edit <n>` · `finish` · `cancel` · `delete <n>` · `toggle <n>` · `list` | Gestión de kits |
| `/cwduels kit effect <n> add TIPO:NIVEL:SEGUNDOS` · `effect <n> clear` | Efectos del kit |
| `/cwduels setmessage <clave> <texto>` | Cambia un mensaje de messages.yml |
| `/cwduels reload` | Recarga configuración, kits, arenas y NPCs |

Alias: `/cwd`.

## Permisos
| Permiso | Por defecto | Descripción |
|---|---|---|
| `craftwarduels.use` | todos | Menú, cola, invitaciones |
| `craftwarduels.admin` | OP | Panel admin, NPCs, arenas, kits, reload |
| `craftwarduels.bypass.commands` | OP | Usar comandos durante un duelo |

## Guía de NPCs
1. Párate donde quieras el NPC y mira hacia donde debe mirar: `/cwduels npc create &c&lDUELOS`.
2. Clic derecho al NPC → abre el menú de duelos.
3. Skin: `/cwduels npc setskin npc1 NombreDelJugador`. Tipo `PLAYER` (por defecto) es un armor stand con la cabeza (skin) del jugador y el equipamiento definido en `npcs.yml` (`equipment`).
4. Otros tipos: `/cwduels npc settype npc1 VILLAGER` (cualquier mob sin IA).
5. Se guardan en `npcs.yml` y reaparecen solos tras reiniciar o recargar chunks.

## Guía de arenas
1. `/cwduels arena create arena1`
2. Párate en el punto del jugador 1: `/cwduels arena setspawn1 arena1`; en el del jugador 2: `setspawn2`.
3. (Recomendado) Esquinas opuestas de la arena: `setpos1` y `setpos2` → los jugadores no podrán salir.
4. (Opcional) `setexit`; `use-exit-location: true` en config.yml los manda ahí al terminar en vez de a su ubicación original.
5. `/cwduels arena enable arena1`. La arena es **compartida**: varios duelos a la vez usan la misma; cada duelista solo ve a su rival: no ve a ningún otro jugador (ni su chat), como si la arena estuviera vacía. Deja `allow-block-place` y `allow-block-break` en `false` para que no se afecten entre sí.

## Guía de kits (FullPvP)
Para reproducir exactamente tu equipamiento FullPvP:
1. Equípate con el kit completo (armadura, espada, pociones, comida, objetos, mano secundaria, encantamientos).
2. `/cwduels kit create fullpvp` — copia tu inventario tal cual (encantamientos y metadatos incluidos).
3. Efectos permanentes: `/cwduels kit effect fullpvp add SPEED:1:-1` (`-1` = infinito).
4. Para modificar un kit: `/cwduels kit edit fullpvp` (tu inventario se respalda y se carga el kit) → cambia lo que quieras → `/cwduels kit finish` (guarda el kit y te devuelve tu inventario) o `/cwduels kit cancel`.
5. `default-kit` en config.yml: nombre de un kit o `random` (kit activo al azar).

## Telarañas
Durante el combate se pueden colocar telarañas aunque haya protección (WorldGuard, etc.). Se borran solas al terminar cada duelo y se restaura el bloque que había. Config: `rules.allow-cobweb` y `rules.max-cobwebs`.

## Visión nocturna
Al entrar al duelo se activa visión nocturna sin partículas (`night-vision` en config.yml) y se quita al terminar.

## Protección del inventario
Antes de entrar al duelo se guarda **en disco** (`plugins/CraftWarDuels/recovery/`) el inventario, armadura, mano secundaria, XP/niveles, efectos, salud, hambre, saturación, modo de juego, vuelo, fuego, aire y ubicación. Al terminar (ganar, perder, morir, salir, desconectarse, rendirse, cancelar, apagar el servidor) se restaura todo y se borra el respaldo. Si el servidor se cae, el jugador lo recupera al volver a entrar.

## Notas técnicas
- NPCs sin Citizens ni paquetes/NMS: son entidades reales (compatibles con 1.20+). Un NPC con skin real de jugador completo requiere paquetes por versión; aquí la skin se muestra en la cabeza de un armor stand.
- Un golpe letal se intercepta (el perdedor no ve pantalla de muerte). Si tiene un tótem de la inmortalidad en mano, el tótem actúa normalmente.

## Spawn al terminar el duelo

Cuando termina un enfrentamiento (gane quien gane, empate o cancelación), a los **2 jugadores** se les restaura su inventario y después se les envía al spawn ejecutando `/spawn`. Config: `spawn-after-duel.enabled` y `spawn-after-duel.command` en config.yml.

Para evitar que el combate/PvP bloquee el `/spawn`: al terminar el duelo se ejecutan los `untag-commands` (consola) sobre los 2 jugadores. Opcional: `/cwduels setlobby` guarda un punto y los jugadores son teletransportados ahí directamente en vez de usar `/spawn`.
