# Firework designer

[中文](editor.md) | [Development notes (Chinese)](development.md)

Right-click the firework table to open the designer. Click the name in the upper left to rename the design. Select **Export** to save it.

| Area | Controls |
| --- | --- |
| Layers | Select a layer. Use **+** to add a sibling or **+ Child** to add a child burst. The eye toggles visibility. |
| Preview | Drag to rotate, scroll to zoom, or select **Reset** to restore the view. |
| Properties | Choose a shape and star type. Drag a value or click to type. Select the gradient to edit colors and open the advanced controls to edit curves. |
| Timeline | Press Space to play or pause. Drag the playhead to seek, move a track to change its delay, or drag handles to adjust burn time, trail lifetime and split timing. One second is 20 ticks. |

## File locations

Paths are relative to the active Minecraft instance’s game directory. If your launcher isolates versions, open the directory for the selected version.

| Content | Directory |
| --- | --- |
| Complete designs | `schematics/skybloom/fireworks/` |
| Layer templates | `schematics/skybloom/templates/` |
| Color palettes | `schematics/skybloom/palettes/` |

Select **Import** to open a design or drop one UTF-8 `.json` file into the designer. The limit is 256 KiB per file. Share the exported file for a single design or copy `schematics/skybloom/` to transfer the entire library.
