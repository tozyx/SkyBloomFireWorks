# SkyBloomFireWorks editor and client settings

Use a Firework Table to open the editor. Creative players can also run `/skybloom editor`. The editor follows the Minecraft language. It scales its controls and preview independently of the HUD to keep text readable and leave room for the timeline.

- Click the pencil to rename a design. Export starts with that name.
- Import lists built-in fireworks with an `@` prefix. You can also drop a JSON file into the editor or read a custom firework held in either hand. Reading keeps the item.
- Click the eye to hide a layer. Its children can still burst, and the hidden state is saved. Use + and − to add and remove layers. Expand the groups on the right to edit the selected layer.
- Drag the preview to rotate, scroll to zoom and drag the timeline to seek. Press Space to play or pause. Test launches a local preview.
- Save a layer with its children, then insert it after a layer, add it as a child or replace the selected branch. Ctrl+Z undoes an insertion.
- Craft in batches of 4, up to 64 fireworks at once. Survival crafting consumes casings, gunpowder, flame minerals and effect materials. The materials list shows available and required amounts. Creative crafting is free.

User files live in the instance directory alongside `mods/`. Look under `schematics/skybloom/` for `fireworks/`, `templates/` and `palettes/`. Changing language leaves user files and names intact.

## Performance

Run `/skybloom settings` and hover over an option for details. Save & apply writes `config/skybloom/performance.json`. The keys and enum values stay the same in all languages.

| Key | Accepted values and purpose |
| --- | --- |
| maxShells | 16, 32, 48, 64, 96 or 128 concurrent fireworks |
| instances | 131072, 262144, 524288, 786432 or 1048576 reserved instances |
| adaptive | true or false. Reduces secondary effects during sustained low FPS |
| target | 30, 45, 60, 75, 90, 120, 144, 165 or 240 FPS for adaptive detail |
| embers, smoke | 0, 25, 50, 75 or 100 percent, set independently |
| trailStep | 1, 2 or 3 ticks between trail samples |
| reflection | 0 off, 1 half resolution, 2 full resolution for supported shaders |
| flash | true or false for environmental illumination |
| warmup | OFF (default), LIGHT, SMART or FULL. Restart the client to apply. Warmup runs after joining a world to reduce first-render stutter only. It does not increase sustained FPS. |
| debug | Developer diagnostics. Enabling this writes large logs to `logs/skybloom/` |

## Environment

The client rereads `config/skybloom/environment.json` when playback starts.

| Key | Default | Range |
| --- | ---: | ---: |
| reflectionBrightness | 1 | 0–8 |
| groundLightRadius | 165 | 0–512 |
| cloudLightAngle | 68 | 0–180 degrees |

## Recipe viewers

With JEI, EMI or REI installed, look up the Firework Table's uses to browse bundled fireworks, flame colors and star effects. Select **Open in editor** to load an example. Undo restores the previous design. When a table is required, close the preview and open a Firework Table to craft the imported project. Ingredient counts show the standard cost for four shells. Check the editor for the final server price.

Look up salt or the cauldron to see boiling time and yield per water level. Place a lit campfire or soul campfire under a cauldron filled with water.
