# SmokePligin

Smoke simulation plugin for Paper **26.4.1** (Minecraft Java 26.4.1, Java 25).

Working furnaces and lit campfires make smoke. Smoke rises, spreads sideways and hurts
players that stand inside thick smoke.

## Build

```
mvn package
```

The jar is `target/SmokePligin-1.0.0.jar`. Put it in `plugins/` and start the server.

## Config (`plugins/SmokePligin/config.yml`)

| Key | Meaning |
| --- | --- |
| `smoke.ticks-per-cycle` | **A** – one cycle every this many ticks |
| `smoke.smoke-per-source` | **B** – default smoke a working source adds per cycle |
| `smoke.max-value` | **C** – maximum smoke in one block |
| `smoke.debuff-threshold` | **X** – used only when `debuffs.levels` is empty |
| `smoke.merge` | merge smoke into a neighbouring block that already has smoke |
| `sources.furnaces` / `campfires` / `blast-furnaces` / `smokers` | which blocks make smoke |
| `sources.require-roof` | a source makes smoke only when it is not under open sky |
| `sources.worlds` | worlds with smoke, `"*"` means all |
| `sky.mode` | `highest` (solid block above) or `light` (skylight 15) |
| `sources.amount.furnace` / `blast-furnace` / `smoker` / `campfire` | smoke (**B**) each source type adds per cycle; a missing type uses `smoke.smoke-per-source`, `0` turns that source off |
| `debuffs.levels` | list of levels: `threshold`, `effects`, optional `action-bar-text`; the highest level below the smoke value wins |
| `debuffs.levels[].effects` | list of `type`, `duration`, `amplifier` |
| `debuffs.action-bar` / `action-bar-text` | action bar warning, `{value}` and `{max}` are replaced |
| `particles.enabled` | show smoke particles in thick smoke blocks |
| `particles.threshold` | blocks with smoke above this value show particles |
| `particles.type` / `count` / `spread` | particle name, particles per block, random spread |
| `debug.refresh-ticks` | how often the debug view is redrawn |
| `debug.default-seconds` | debug view time when the command has no time argument |
| `debug.all-particle` / `origin-particle` | particles for `/smoke debug all` and `/smoke debug from` |
| `storage.save-every-cycles` | save `data.yml` every N cycles, `0` disables |
| `storage.persist` | keep smoke after a restart |
| `limits.max-y` / `min-y` | vertical limits for smoke |
| `limits.max-blocks-per-cycle` | hard limit of blocks handled per cycle, `0` = no limit |

## Cycle

Every **A** ticks:

1. Existing smoke is processed from the top down:
   - under open sky → the smoke disappears;
   - empty block above → the smoke moves up one block;
   - free sides → the whole amount is split equally between the current block and
     every free side (all 4 free sides = 5 equal parts, a plus shape);
   - no free side → the smoke stays.
   - a side that is almost full takes only what fits; the extra comes back, so smoke
     does not disappear when it splits.
2. Then every working source adds its amount of smoke to the block above it.
3. A block with smoke **C** is solid for other smoke. The smoke level of the player's
   **head block** counts: a player at Y=65 is inside the smoke of Y=66. If the smoke is
   above a level threshold, the effects of the highest matching level apply.

## Commands

`/smoke` works from the console and from the game, permission `smokeplugin.command`.

```
/smoke help
/smoke reload
/smoke tick
/smoke stats
/smoke info <x> <y> <z> [world]
/smoke set <x> <y> <z> <value> [world]
/smoke add <x> <y> <z> <value> [world]
/smoke remove <x> <y> <z> [world]
/smoke clear [world]
/smoke save
/smoke debug all [world] [seconds]
/smoke debug from <x> <y> <z> [world] [seconds]
/smoke debug off
```

`/smoke debug all` shows every smoke block as particles. `/smoke debug from` shows only
the smoke cloud connected to one block: the count of particles grows with the smoke
value. The view stops by itself after the given time, or use `/smoke debug off`.
