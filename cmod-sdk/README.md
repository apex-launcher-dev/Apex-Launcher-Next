# CryoMod SDK — Launcher Mods (.cmod)

Tools to make Launcher Mods (.cmod) for Cryogenic Launcher.
The full guide is [`CryoMod-Tutorial.txt`](../CryoMod-Tutorial.txt), in the root of the repository.

- `build.sh` — builds a mod folder into a `.cmod` (uses the API in
  `CryogenicLauncher/src/main/java/com/russoviller/cryogenic/cmod/api`).
- `example/` — a complete example mod (one feature, launcher-style UI).
  Its ready-made `.cmod` is [`CryoMod-Example.cmod`](../CryoMod-Example.cmod).
- `example-hud/` — API 2 showcase (CryoHUD): settings in the launcher, and in game
  an FPS/clock HUD, a quick command button, auto-walk and chat mention alerts.
  Its ready-made `.cmod` is [`CryoMod-CryoHUD.cmod`](../CryoMod-CryoHUD.cmod).
- `example-widgets/` — API 3 showcase (CryoWidgets): floating widgets in the game
  (YouTube player and notes) and a "Quick commands" window, managed in Cryo-Mode › CryoMods.
  Its ready-made `.cmod` is [`CryoMod-Widgets.cmod`](../CryoMod-Widgets.cmod).
- `example-client/` — API 4 showcase (Client Demo): a client style menu on the phone screen, an
  info HUD drawn by the client side running inside Minecraft Java (coordinates, FPS, direction),
  fullbright and a Cryo-Mode menu style picker.
  Its ready-made `.cmod` is [`CryoMod-ClientDemo.cmod`](../CryoMod-ClientDemo.cmod).

```bash
cd cmod-sdk
ANDROID_HOME=/path/to/android-sdk ./build.sh example
# OK: out/russoviller.example.cmod
```

Optional folders next to `src/`: `assets/`, `game/` (files for the game side, e.g. a
`-javaagent` jar) and `libs/` (.jar libraries compiled into the mod).
API 4: `client-src/` (client side, plain Java that runs inside Minecraft Java, compiled for Java 8
into `client/client.jar`) and `client-libs/` (its .jar libraries). A mod can have only a client
side (no `src/`). `menu/` (API 4): a menu skin (`menu.json`, images and fonts) that changes the
Cryo-Mode menu by itself when the mod is turned on, with modules, settings and HUD widgets drawn by
the Launcher (keystrokes, CPS, armor durability, coordinates...). A mod can have only `menu/` and
`cmod.json` (`"menu": "menu/menu.json"`), with no code at all. See sections 22 to 24 of the tutorial.

Requires JDK 17+ and the Android SDK (platform + build-tools).

> ⚠ A .cmod runs code inside the launcher (and, with API 2+, inside the game). Only install mods from people you trust.
