![Advanced XRay Prism](logo.png)

# Advanced XRay Prism

A client-side X-ray mod for Forge: pick the blocks you want to find and see them outlined through walls, each in its own colour.

Advanced XRay Prism is a modified version of [Advanced XRay](https://github.com/AdvancedXRay/XRay-Mod) by the AdvancedXRay Team. It keeps the original's menu, block list and keybinds, and reworks how blocks are found and shown.

## What's different

**Colours that tell blocks apart**
- A block you add starts with a colour picked from its own textures, kept distinct from the colours you already use. The edit screen has an **Auto colour** button to pick again.
- A legend in the corner lists the blocks found around you with their outline colour, icon and count, most found first.

**Outlines that fit**
- Outlines follow each block's real shape, so chests, slabs and torches are outlined as they look, not as full cubes.
- Touching blocks of the same kind get one outline around the whole group.
- A dark edge behind the lines keeps them readable on any background.

**Know what you're looking at**
- The group of found blocks under your crosshair is highlighted, even through walls, and named below the crosshair with its count and distance, e.g. *Diamond Ore ×8 · 9 blocks away*.

**Fast**
- Found blocks are remembered per 16×16×16 section, so moving only scans the newly covered area and standing still scans nothing.
- Scanning runs on its own thread, and outlines are drawn from one GPU buffer.
- Blocks that change are picked up straight away, also in multiplayer, where the original missed them.

**Works with shaders**
- Tested with Rubidium and Oculus with Complementary shaders.

## How to use

| Key | Action |
|---|---|
| `G` | Open the menu: add blocks, edit their colours, set the scan distance, show lava |
| `\` | Turn X-ray on or off |

Both keys can be changed in *Options → Controls*.

## Scan area

X-ray looks at a box around you. The **Distance** set in the menu is how far it reaches to each side, 8 to 256 blocks, and in height it always covers from 92 blocks below you to 32 above (within y 0 to 255). The first line of the legend shows the current area, e.g. "Area: 97×97 blocks · y 0 to 109".

The legend counts every block found in that box, including ones far below you or behind you, so it can count blocks that aren't on your screen. Look down or turn around to see their outlines.

## Settings

In `config/xray-client.toml` (or a config menu mod):

| Setting | Default | What it does |
|---|---|---|
| `showOverlay` | on | The "XRay Active" indicator |
| `hudCorner` | TOP_LEFT | Top corner for the indicator and the legend: `TOP_LEFT` or `TOP_RIGHT` |
| `hudOffsetRows` | 0 | Empty lines above the indicator and the legend, e.g. to make room for a minimap |
| `showLegend` | on | The list of found blocks |
| `showTargetName` | on | The highlight and name of the blocks under the crosshair |
| `mergeOutlines` | on | One outline around touching blocks of the same kind |
| `outlineShadow` | on | The dark edge behind the outlines |
| `outlineThickness` | 1.0 | Line thickness, 1.0 to 5.0 |
| `performanceLogging` | off | Writes scan and draw timings to the log |

## Versions

Forge, client only: it isn't needed on servers.

| Minecraft | Forge | Latest Prism version |
|---|---|---|
| 1.16.5 | 36 or newer | 1.0.0 |

## Fair play

X-ray gives you an advantage other players don't have. Only use it where it's allowed: in single player, or on servers whose rules permit it.

## Credits and license

Advanced XRay Prism is based on [Advanced XRay](https://github.com/AdvancedXRay/XRay-Mod) by the AdvancedXRay Team (Michael Hillcox / ErrorMikey and contributors). It was modified by Gvxwsur in 2026.

Like the original, it is free software under the [GNU General Public License v3.0](https://www.gnu.org/licenses/gpl-3.0.html). The source code, including every change made to the original, is at [github.com/U15383319/Xray-Unofficial](https://github.com/U15383319/Xray-Unofficial).

This is not an official release: please report problems with it here, not to the original authors.
