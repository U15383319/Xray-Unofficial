## [1.0.0]

First release of Advanced XRay Prism, based on Advanced XRay 2.0.0 for Minecraft 1.12.2. Earlier history is in the [original changelog](https://github.com/AdvancedXRay/XRay-Mod/blob/main/CHANGELOG.md).

### Added

- New blocks start with a colour picked from their own textures, distinct from the colours already in use, and the edit screen has an "Auto colour" button
- A legend of the blocks found around you, with outline colour, icon and count
- The found blocks under the crosshair are highlighted, even through walls, and named with their count and distance
- Outlines follow each block's real shape, and touching blocks of the same kind share one outline
- A dark edge behind the outlines keeps them readable on any background
- Options "Outline shadow", "Merge touching outlines", "Show looked-at block name", "Show block legend" and "Performance logging"
- Options "HUD corner" and "HUD offset rows" put the indicator and the legend in the top left or top right corner, as many lines down as you like
- French translation of the new text

### Changed

- Found blocks are remembered per section: moving only scans newly covered sections, standing still scans nothing
- Scanning runs on its own thread, and the outlines are built there and drawn from one GPU buffer
- A changed block only rescans its section
- Each frame draws all outlines in one call instead of one per block
- The menu's distance button says its unit ("Distance: 48 blocks"), and the help screen explains the area that is scanned
- The legend starts with the area its counts cover, including the height range
- The mod is named Advanced XRay Prism and has its own version numbers; its id is still `xray`

### Fixed

- Blocks broken or placed in multiplayer weren't picked up
- With OptiFine shaders, outlines had the wrong colours, hid behind clouds or didn't show
- The translations didn't load
