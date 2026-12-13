#!/bin/sh
# Builds the DynmapReborn plugin jar without Maven (the 2011 Bukkit Maven repositories are gone).
#
# Requirements:
#   - A JDK (any version that supports --release 8, i.e. JDK 9 or newer)
#   - The CraftBukkit 1060 jar (Minecraft Beta 1.7.3) at lib/craftbukkit.jar
#     (not included in this repository - copy your own server jar there)
#
# Output: dist/DynmapReborn-<version>.jar

set -e
cd "$(dirname "$0")"

CB=lib/craftbukkit.jar
if [ ! -f "$CB" ]; then
    echo "Missing $CB - copy your CraftBukkit 1060 server jar there first." >&2
    exit 1
fi

VERSION=$(sed -n 's/^version: *"\{0,1\}\([^"]*\)"\{0,1\} *$/\1/p' src/main/resources/plugin.yml)

rm -rf build dist
mkdir -p build/stubs build/classes dist

# Compile-only stubs for the optional Permissions plugin
javac -nowarn --release 8 -encoding UTF-8 -cp "$CB" -d build/stubs \
    $(find buildtools/stubs -name '*.java')

# Plugin classes (Java 8 bytecode)
javac -nowarn --release 8 -encoding UTF-8 -cp "$CB:build/stubs" -d build/classes \
    $(find src/main/java -name '*.java')

# Package classes + resources (plugin.yml, texture.txt, templates, ...)
# Manifest: original Dynmap build info (Built-By: jenkins) plus Reborn-Built-By
jar cfm "dist/DynmapReborn-$VERSION.jar" buildtools/MANIFEST.MF -C build/classes . -C src/main/resources .

echo "Built dist/DynmapReborn-$VERSION.jar"
