#!/usr/bin/env bash
# Builds CryoBridge.jar (Cryogenic client bridge, the -javaagent that runs the client side of
# CryoMods inside Minecraft Java) into src/main/assets/components/launcher/.
#
# Needs JDK 11+ and the ASM 9.10.1 jars (asm, asm-tree, asm-commons). They are looked up in the
# Gradle cache (~/.gradle) or can be given with ASM_DIR=/folder/with/the/jars.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
OUT="${1:-$HERE/../src/main/assets/components/launcher/CryoBridge.jar}"
ASM_VER=9.10.1
find_jar() {
  if [ -n "${ASM_DIR:-}" ]; then ls "$ASM_DIR"/$1-$ASM_VER.jar; return; fi
  find "${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1/org.ow2.asm/$1/$ASM_VER" -name "$1-$ASM_VER.jar" | head -1
}
ASM="$(find_jar asm)"; TREE="$(find_jar asm-tree)"; COMMONS="$(find_jar asm-commons)"
[ -f "$ASM" ] && [ -f "$TREE" ] && [ -f "$COMMONS" ] || { echo "ASM $ASM_VER jars not found"; exit 1; }
WORK="$(mktemp -d)"; trap 'rm -rf "$WORK"' EXIT
mkdir -p "$WORK/classes" "$WORK/tools"
javac --release 8 -nowarn -Xlint:-options -encoding UTF-8 -cp "$ASM:$TREE:$COMMONS" -d "$WORK/classes" $(find "$HERE/src" -name '*.java')
(cd "$WORK/classes" && jar cf "$WORK/bridge.jar" .)
javac -nowarn -cp "$ASM:$COMMONS" -d "$WORK/tools" "$HERE/tools/Relocate.java"
mkdir -p "$(dirname "$OUT")"
java -cp "$WORK/tools:$ASM:$TREE:$COMMONS" Relocate "$OUT" "$WORK/bridge.jar" "$ASM" "$TREE" "$COMMONS"
echo "OK: $OUT ($(du -h "$OUT" | cut -f1))"
