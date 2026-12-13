# DynmapReborn

A maintained fork of [Dynmap](https://github.com/webbukkit/dynmap) 0.21 for **CraftBukkit 1060 (Minecraft Beta 1.7.3)**.

Dynmap renders a live, Google Maps-style map of your Minecraft world in a web browser. DynmapReborn keeps the original 0.21 plugin and fixes bugs that affect Beta 1.7.3 servers today, without changing existing features.

The full history of the original Dynmap project up to its 0.21 release is kept in this repository; DynmapReborn changes start after the `0.21` tag.

## Changes

### 1.0.3
- Player faces on the map now load skins from `https://minotar.net/skin/<name>`, falling back to `https://mc-heads.net/skin/<name>`, then the built-in Steve skin. Mojang's old skin server (`s3.amazonaws.com/MinecraftSkins`) no longer works, so every player showed as Steve.
- Modern 64×64 skins (transparent background) now produce correct faces; old 64×32 skins are unchanged.

### 1.0.2
- Plugin renamed to **DynmapReborn**. Its data folder is now `plugins/DynmapReborn` (rename an existing `plugins/dynmap` folder to keep your config, web files and tiles). The `/dynmap` command and `dynmap.*` permission nodes are unchanged.
- HD maps: "crash slabs" (block 43 and 44 with data 4–15) are now drawn with the smooth stone slab texture instead of black.
- HD maps: furnace (61) now shows the unlit front; burning furnace (62) is now drawn as a lit furnace instead of planks.

## Requirements
- CraftBukkit 1060 (Beta 1.7.3)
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
