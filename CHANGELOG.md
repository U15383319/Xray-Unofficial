## [1.0.0]

First release of Advanced XRay Prism, based on Advanced XRay 2.13.0 for Minecraft 1.19.2. Earlier history is in the [original changelog](https://github.com/AdvancedXRay/XRay-Mod/blob/main/CHANGELOG.md).

### Added

- New blocks start with a colour picked from their own textures, distinct from the colours already in use, and the edit screen has an "Auto colour" button
- A legend of the blocks found around you, with outline colour, icon and count
- The found blocks under the crosshair are highlighted, even through walls, and named with their count and distance
- Outlines follow each block's real shape, and touching blocks of the same kind share one outline
- A dark edge behind the outlines keeps them readable on any background
- Options `outlineShadow`, `mergeOutlines`, `showTargetName`, `showLegend` and `performanceLogging`
- Options `hudCorner` and `hudOffsetRows` put the indicator and the legend in the top left or top right corner, as many lines down as you like
- French translation of the new text

### Changed

- Found blocks are remembered per section: moving only scans newly covered sections, standing still scans nothing
- Scanning runs on its own thread, and the outlines are built there and drawn from one GPU buffer
- A changed block only rescans its section
- Outlines are drawn after the whole level instead of after the solid blocks, so entities and water don't cover them and they stay sharp with Oculus shader packs
- Drawing many outlines is much faster: lines are no longer anti-aliased
- The menu's distance button shows the area that is scanned (e.g. "Area: 7×7 chunks") instead of a number that didn't match it, and its tooltip says the scan covers the whole world height
- The legend starts with the area its counts cover
- The mod is named Advanced XRay Prism and has its own version numbers; its id is still `xray`

### Fixed

- Blocks broken or placed in multiplayer weren't picked up
- `outlineThickness` had no effect
- Outlines shook when far from the world's centre
- The "XRay Active" indicator was drawn up to 52 times a frame
