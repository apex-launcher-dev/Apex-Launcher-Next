package com.russoviller.clientdemo;

import com.russoviller.cryogenic.client.api.CryoCamera;
import com.russoviller.cryogenic.client.api.CryoCanvas;
import com.russoviller.cryogenic.client.api.CryoClient;
import com.russoviller.cryogenic.client.api.CryoClientMod;
import com.russoviller.cryogenic.client.api.CryoClientPrefs;
import com.russoviller.cryogenic.client.api.Ref;

/**
 * Client side: runs inside Minecraft Java. Reads the player with Mojang names (works on 1.14.4 to
 * 26.x, vanilla/Fabric/Forge/NeoForge) and draws a small HUD with CryoCanvas.
 */
public class DemoClient implements CryoClientMod {
    private CryoClient client;
    private CryoClientPrefs prefs;
    private volatile boolean coords, fps, facing, fullbright;
    private volatile float size = 14f;
    private Double savedGamma;
    private int frame;

    @Override
    public void onLoad(CryoClient client) {
        this.client = client;
        this.prefs = client.getPreferences();
        readPrefs();
        client.addMessageListener("set", (channel, key) -> readPrefs());
        client.onTick(this::tick);
        client.onFrame(this::frame);
        client.log("Client Demo loaded (" + client.getMinecraftVersion() + ", " + client.getLoader() + ", names: " + client.getNamespace() + ")");
    }

    @Override
    public void onGameReady(CryoClient client) {
        client.send("hello", "running on Minecraft " + client.getMinecraftVersion());
    }

    private void readPrefs() {
        coords = prefs.getBoolean("hud.coords", true);
        fps = prefs.getBoolean("hud.fps", true);
        facing = prefs.getBoolean("hud.facing", true);
        fullbright = prefs.getBoolean("fullbright", false);
        size = prefs.getFloat("hud.size", 14f);
    }

    private void tick() {
        //fullbright: the gamma option (OptionInstance on 1.19+, a double field on older versions)
        Ref options = client.options();
        if (!options.exists()) return;
        Ref gamma = options.get("gamma");
        boolean instance = gamma.exists() && !(gamma.raw() instanceof Number);
        double current = instance ? gamma.get("value").asDouble(1.0) : gamma.asDouble(1.0);
        if (fullbright && current < 15.0) {
            if (savedGamma == null) savedGamma = current;
            if (instance) gamma.set("value", 15.0); else options.set("gamma", 15.0);
        } else if (!fullbright && savedGamma != null) {
            if (instance) gamma.set("value", savedGamma); else options.set("gamma", savedGamma);
            savedGamma = null;
        }
    }

    private void frame(CryoCamera cam) {
        //10 vezes por segundo já basta para texto
        if (++frame % 6 != 0) return;
        CryoCanvas canvas = client.canvas("hud");
        Ref player = client.player();
        if (!player.exists() || !(coords || fps || facing)) {
            canvas.clear();
            return;
        }
        StringBuilder text = new StringBuilder();
        if (coords) {
            text.append(String.format(java.util.Locale.ROOT, "XYZ  %.1f  %.1f  %.1f",
                player.call("getX").asDouble(0), player.call("getY").asDouble(0), player.call("getZ").asDouble(0)));
        }
        if (fps) {
            if (text.length() > 0) text.append('\n');
            text.append("FPS  ").append(client.minecraft().call("getFps").asInt(0));
        }
        if (facing) {
            float yaw = ((cam.getYaw() % 360f) + 360f) % 360f;
            String[] dirs = {"South", "West", "North", "East"};
            if (text.length() > 0) text.append('\n');
            text.append("Facing  ").append(dirs[Math.round(yaw / 90f) % 4]);
        }
        canvas.text(0.012f, 0.02f, text.toString(), size, 0xFFFFFFFF, 0);
        canvas.commit();
    }
}
