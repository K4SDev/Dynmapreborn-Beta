![DynmapReborn: Dynmap for Minecraft Beta 1.7.3, CraftBukkit 1060 and Project Poseidon](docs/banner.png)

# DynmapReborn

A maintained fork of [Dynmap](https://github.com/webbukkit/dynmap) 0.21 for **CraftBukkit 1060 (Minecraft Beta 1.7.3)** and **Project Poseidon**.

Dynmap renders a live, Google Maps-style map of your Minecraft world in a web browser. DynmapReborn keeps the original 0.21 plugin and fixes bugs that affect Beta 1.7.3 servers today, without changing existing features.

The full history of the original Dynmap project up to its 0.21 release is kept in this repository; DynmapReborn changes start after the `0.21` tag.

## Fixes and features
Compared to the original Dynmap 0.21:
- **Player skins work again:** faces load from Minotar / mc-heads.net instead of Mojang's shut-down skin server.
- **Modern 64×64 skins** show correct faces on the map.
- **Crash slabs** (block 43/44, data 4–15) are drawn on HD maps instead of black.
- **Furnaces** look right on HD maps: unlit furnace (61) and lit furnace (62, previously drawn as planks).
- **Trapdoors** show their real shape on HD maps: full-size and flat when closed, standing upright against the correct side when open.
- **Six-sided pistons** (normal and sticky, data 6/7/14/15) are drawn with the piston face on every side, as in game.
- **Faster HD map rendering** (about 30% in testing), with pixel-identical results.
- **Smaller map files**: tiles are saved about 12–17% smaller with identical pixels, and `/dynmap optimizetiles` shrinks existing tiles without re-rendering.
- **Works on Project Poseidon** as well as CraftBukkit 1060: rendering, live map updates, web chat and every command, tested with pixel-identical results on both.
- **Builds without Maven** using `build.sh`, as the 2011 Bukkit repositories are gone.

## Downloads and release notes
Each version's jar and its changes are on the [Releases page](https://github.com/K4SDev/Dynmapreborn-Beta/releases).

## Requirements
- CraftBukkit 1060 (Beta 1.7.3) or Project Poseidon
- Java 8 or newer on the server

## Installing
1. Stop the server and remove any older Dynmap / DynmapReborn jar from `plugins/`.
2. If upgrading from the original Dynmap, rename `plugins/dynmap` to `plugins/DynmapReborn`.
3. Put `DynmapReborn-<version>.jar` in `plugins/` and start the server.
4. Re-render changed areas, e.g. `/dynmap radiusrender 100` or `/dynmap fullrender`.

## Building
The original Maven build no longer works (the 2011 Bukkit repositories are gone). Use the build script instead:

1. Copy your CraftBukkit 1060 server jar to `lib/craftbukkit.jar` (it is not included in this repository).
2. Run `./build.sh` (needs JDK 9 or newer).
3. The plugin jar is written to `dist/DynmapReborn-<version>.jar`.

## Credits
Original Dynmap by FrozenCow, mikeprimm, zeeZ and contributors.
