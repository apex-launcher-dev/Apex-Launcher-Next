package com.russoviller.cryogenic.client.api;

import java.io.File;

/**
 * API 4: what the Launcher offers to the client side of a mod (inside Minecraft Java).
 *
 * <h3>Mojang names everywhere</h3>
 * Classes, fields and methods are always written with the official Mojang names
 * (e.g. "net.minecraft.client.Minecraft", "player", "getX"), the same names used by the game
 * sources and by Mojmap. The Launcher translates them to the names the running game really uses:
 * <ul>
 *   <li>26.1+ (no obfuscation), NeoForge and Forge 1.20.6+: the names are the same;</li>
 *   <li>Fabric/Quilt (1.14.4 to 1.21.x): translated to intermediary;</li>
 *   <li>Vanilla/OptiFine 1.14.4 to 1.21.x: translated to the obfuscated names;</li>
 *   <li>Forge 1.17 to 1.20.4: translated to SRG.</li>
 * </ul>
 * The same mod works on all of them. {@link #getNamespace()} says which one is running.
 *
 * <h3>Threads</h3>
 * Game objects must be read/changed on the game thread: inside {@link #onTick}, {@link #onFrame},
 * hooks, or code passed to {@link #runOnGameThread}. Message listeners run on the bridge thread.
 */
public interface CryoClient {

    int getApiVersion();

    String getModId();

    /** Private data folder of the mod (same as the Android side). */
    File getDataDirectory();

    /** Folder with the .cmod files (read only). */
    File getModDirectory();

    /** Game folder of the running instance. */
    File getGameDirectory();

    /** Minecraft version (e.g. "1.21.1", "26.1"). */
    String getMinecraftVersion();

    /** Mod loader of the instance: "vanilla", "fabric", "quilt", "forge", "neoforge" or "optifine". */
    String getLoader();

    /**
     * Names the running game uses: "named" (Mojang), "intermediary", "official" (obfuscated) or
     * "srg". {@link Ref} and {@link #hook} translate for you; this is only informative.
     */
    String getNamespace();

    /** Settings shared with the Android side of the mod (same file as CryoModPrefs). */
    CryoClientPrefs getPreferences();

    /** Writes to the game log and to the mod log (Launcher Mods › Logs). */
    void log(String message);

    // ------------------------------------------------------------------ Android side link

    /** Sends a message to the Android side of this mod (CryoGameApi#addClientListener). */
    void send(String channel, String message);

    /** Receives messages that the Android side sends with CryoGameApi#sendToClient. Bridge thread. */
    void addMessageListener(String channel, CryoClientMessageListener listener);

    void removeMessageListener(String channel, CryoClientMessageListener listener);

    /** True when the link with the Launcher (Android side) is open. */
    boolean isLinked();

    // ------------------------------------------------------------------ game access

    /** True after the first client tick (Minecraft.getInstance() exists). */
    boolean isGameReady();

    /** Minecraft.getInstance(), or an empty Ref before the game exists. */
    Ref minecraft();

    /** The local player (Minecraft.player), or an empty Ref (no world). */
    Ref player();

    /** The client world (Minecraft.level), or an empty Ref. */
    Ref level();

    /** Game options (Minecraft.options). */
    Ref options();

    /** Static access to a game class: type("net.minecraft.world.item.Items").get("DIAMOND"). */
    Ref type(String mojangClassName);

    /** Wraps any object to read it with Mojang names. */
    Ref wrap(Object object);

    /** The runtime Class for a Mojang class name, or null. */
    Class<?> findClass(String mojangClassName);

    /** Runtime name of a Mojang class name (e.g. "net.minecraft.class_310" on Fabric). */
    String runtimeClassName(String mojangClassName);

    /** Runs the action on the game thread at the next client tick (or right away if already there). */
    void runOnGameThread(Runnable action);

    // ------------------------------------------------------------------ events

    /** After each client tick (20 per second while the game runs). Game thread. */
    void onTick(Runnable listener);

    /** After each frame is rendered. Render thread (the game thread on the client). */
    void onFrame(CryoFrameListener listener);

    /** The player joined a world (or changed dimension/server). Game thread. */
    void onWorldJoin(Runnable listener);

    /** The player left the world. Game thread. */
    void onWorldLeave(Runnable listener);

    // ------------------------------------------------------------------ hooks

    /**
     * Injects a callback into a game method, like a Mixin @Inject. Works for any class of the
     * game. Can be called at any time: classes already loaded are re-transformed.
     *
     * @param mojangClass class that DECLARES the method (Mojang name)
     * @param method      method name (Mojang name); "&lt;init&gt;" for constructors
     * @param descriptor  JVM descriptor with Mojang names to pick one overload (e.g.
     *                    "(Lnet/minecraft/world/entity/Entity;)V"), or null for all overloads
     * @param at          {@link At#HEAD} (start, can cancel) or {@link At#RETURN} (end, can change
     *                    the returned value)
     */
    CryoHook hook(String mojangClass, String method, String descriptor, At at, CryoHookCallback callback);

    // ------------------------------------------------------------------ drawing

    /** Camera of the last rendered frame and world to screen projection. */
    CryoCamera camera();

    /**
     * A drawing layer over the game, drawn by the Launcher (works the same on every Minecraft
     * version and renderer). Each layer keeps its last committed frame.
     */
    CryoCanvas canvas(String layer);

    // ------------------------------------------------------------------ ready-made game info

    /**
     * Position, facing, FPS, CPS, pressed keys, armor and hand items with durability, effects,
     * biome, time... read by the bridge on every frame (any version, no hooks needed).
     */
    CryoGameStats stats();

    // ------------------------------------------------------------------ modules (Cryo-Mode menu)

    /**
     * True when the module (declared in menu/menu.json of this mod, or added by its Android side
     * with CryoGameApi#addModule) is turned on in the Cryo-Mode menu. Any thread.
     */
    boolean isModuleEnabled(String moduleId);

    /** A setting of a module as text ("true", "0.75", "#FF33AAFF", "Blue"), or def. */
    String getModuleSetting(String moduleId, String key, String def);

    float getModuleSetting(String moduleId, String key, float def);

    boolean getModuleSetting(String moduleId, String key, boolean def);

    /** Called (game thread) when a module is turned on/off or a setting changes. */
    void addModuleListener(CryoModuleListener listener);

    void removeModuleListener(CryoModuleListener listener);

    // ------------------------------------------------------------------ chat

    /** Runs a command as the player ("time query day", no "/"). False when not in a world. */
    boolean sendCommand(String command);

    /** Sends a chat message as the player. False when not in a world. */
    boolean sendChat(String message);

    /** Shows a message in the player's chat (only on this phone). */
    boolean showMessage(String message);

    // ------------------------------------------------------------------ world, entities and events

    /** The player of this phone as an entity (smoothed position), or null without a world. Game thread. */
    CryoEntity self();

    /** The entity under the crosshair (target HUDs), or null. Game thread. */
    CryoEntity target();

    /** Entities within the radius (blocks) around the player, nearest first (max 256). Game thread. */
    java.util.List<CryoEntity> entities(double radius);

    /** Attack, damage, jump, landing, footsteps and nearby entities being hurt. */
    void addPlayerListener(CryoPlayerListener listener);

    void removePlayerListener(CryoPlayerListener listener);

    // ------------------------------------------------------------------ internet

    /**
     * Downloads a text (JSON...) in the background, e.g. the list of players that own a cosmetic
     * hosted by the mod author ({"uuid": "wings"...}). https/http only, up to 2 MB, 15 s timeout.
     * The callback runs on the game thread.
     */
    void fetch(String url, CryoFetchCallback callback);

    /** Sends a text (JSON...) with POST and reads the answer. Same limits as {@link #fetch}. */
    void post(String url, String contentType, String body, CryoFetchCallback callback);
}
