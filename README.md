![Advanced XRay Prism](publish/logo.png)

# Advanced XRay Prism

A client-side X-ray mod for Forge: pick the blocks you want to find and see them outlined through walls, each in its own colour.

Advanced XRay Prism is a modified version of [Advanced XRay](https://github.com/AdvancedXRay/XRay-Mod) by the AdvancedXRay Team. It keeps the original's menu, block list and keybinds, and reworks how blocks are found and shown. It is not an official release.

## What's different

- **Colours that tell blocks apart.** A block you add starts with a colour picked from its own textures, distinct from the colours you already use; the edit screen has an **Auto colour** button. A legend lists the blocks found around you with their colour, icon and count.
- **Outlines that fit.** Outlines follow each block's real shape (chests, slabs, torches), touching blocks of the same kind share one outline, and a dark edge keeps them readable on any background.
- **Know what you're looking at.** The found blocks under your crosshair are highlighted, even through walls, and named with their count and distance, e.g. *Diamond Ore ×8 · 9 blocks away*.
- **Fast.** Found blocks are remembered per 16×16×16 section, so standing still scans nothing and moving only scans the new area. Scanning runs on its own thread, outlines are drawn from one GPU buffer, and changed blocks are picked up straight away, also in multiplayer.
- **Works with shaders.** Outlines are drawn after the rest of the world, so shader packs don't cover or recolour them.

## Versions

Each Minecraft version lives on its own branch. `main` follows the newest one.

| Minecraft | Forge | Branch | Prism | Shaders tested with |
|---|---|---|---|---|
| 1.20.1 | 47 or newer | [`1.20.1-forge`](https://github.com/U15383319/Xray-Unofficial/tree/1.20.1-forge) | 1.0.0 | Embeddium, Oculus |
| 1.19.2 | 43 or newer | [`1.19.2-forge`](https://github.com/U15383319/Xray-Unofficial/tree/1.19.2-forge) | 1.0.0 | Rubidium, Oculus |
| 1.18.2 | 40 or newer | [`1.18.2-forge`](https://github.com/U15383319/Xray-Unofficial/tree/1.18.2-forge) | 1.0.0 | – |
| 1.16.5 | 36 or newer | [`1.16.5-forge`](https://github.com/U15383319/Xray-Unofficial/tree/1.16.5-forge) | 1.0.0 | Rubidium, Oculus |
| 1.12.2 | 14.23.5 | [`1.12.2-forge`](https://github.com/U15383319/Xray-Unofficial/tree/1.12.2-forge) | 1.0.0 | OptiFine |

The mod is client only: it isn't needed on servers. Its id is still `xray`, so it can't be installed next to the original Advanced XRay.

## How to use

| Key | Action |
|---|---|
| `G` (`Z` on 1.12.2) | Open the menu |
| `\` | Turn X-ray on or off |

Both keys can be changed in *Options → Controls*.

In the menu, add a block from your hand, the block you're looking at, or a searchable list. It gets an automatic colour you can keep or change; click a block in the list to turn it on or off, and shift-click it to change its name or colour.

The settings (overlay, legend and their corner and offset, target name, merged outlines, outline edge and thickness) are in `config/xray-client.toml`, or `config/advanced_xray.cfg` on 1.12.2. Each branch's [`publish/description.md`](publish/description.md) lists them.

## Scan area

X-ray scans an area around you, and the legend counts every block found in it, including blocks far below you or behind you that aren't on your screen. The first line of the legend and the menu's distance button show the current area. How the area is measured depends on the version:

| Version | Distance setting | Horizontal area | Height |
|---|---|---|---|
| 1.18.2, 1.19.2, 1.20.1 | 1×1 to 15×15 chunks | Whole chunks around the chunk you're in, 16 to 240 blocks across | The whole world |
| 1.12.2, 1.16.5 | 8 to 256 blocks to each side | A square around you, e.g. 97×97 blocks at 48 | From 92 blocks below you to 32 above |

## Building

Check out the branch of the version you want and run `./gradlew build`; the jar ends up in `build/libs`.

| Branch | JDK to run Gradle | The mod targets |
|---|---|---|
| `1.20.1-forge`, `1.19.2-forge`, `1.18.2-forge` | 17 | Java 17 |
| `1.16.5-forge` | 17 (with a Java 11 toolchain) | Java 8 |
| `1.12.2-forge` | 25 | Java 8 |

## Fair play

X-ray gives you an advantage other players don't have. Only use it where it's allowed: in single player, or on servers whose rules permit it.

## Credits and license

Advanced XRay Prism is based on [Advanced XRay](https://github.com/AdvancedXRay/XRay-Mod) by the AdvancedXRay Team (Michael Hillcox / ErrorMikey and contributors). It was modified by Gvxwsur in 2026; the commit history of each branch shows every change made to the original.

Like the original, it is free software under the [GNU General Public License v3.0](LICENSE).

Please report problems with Prism here, not to the original authors.
