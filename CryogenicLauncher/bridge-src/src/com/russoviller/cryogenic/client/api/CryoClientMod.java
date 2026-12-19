package com.russoviller.cryogenic.client.api;

/**
 * API 4: client side of a Launcher Mod, running INSIDE Minecraft Java (the game JVM), like a
 * Fabric/Forge client mod but loader independent. Declare the class in cmod.json as "clientMain"
 * and put the compiled jar in the .cmod as client/client.jar (the SDK build.sh does it from the
 * client-src/ folder).
 *
 * <p>Code here is plain Java (Java 8 bytecode) and runs in the game process: it can read and
 * change the game through {@link Ref} (Mojang names, any version 1.14.4+ and any loader), hook
 * game methods ({@link CryoClient#hook}), draw over the game ({@link CryoCanvas}) and talk to the
 * Android side of the same mod (gameMain) with {@link CryoClient#send}.</p>
 */
public interface CryoClientMod {
    /**
     * Called before Minecraft starts (the game classes are not loaded yet). Register hooks and
     * listeners here: hooks registered now are applied when the game classes load.
     */
    void onLoad(CryoClient client) throws Exception;

    /** Minecraft is running (first client tick). Called on the game thread. */
    default void onGameReady(CryoClient client) throws Exception {}

    /** The game is closing. */
    default void onGameExit() {}
}
