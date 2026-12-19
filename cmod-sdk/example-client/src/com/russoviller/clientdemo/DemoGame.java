package com.russoviller.clientdemo;

import com.russoviller.cryogenic.cmod.api.CryoClientMenu;
import com.russoviller.cryogenic.cmod.api.CryoClientMenuPage;
import com.russoviller.cryogenic.cmod.api.CryoGameApi;
import com.russoviller.cryogenic.cmod.api.CryoGameMod;
import com.russoviller.cryogenic.cmod.api.CryoGameWindow;
import com.russoviller.cryogenic.cmod.api.CryoMenuStyle;
import com.russoviller.cryogenic.cmod.api.CryoModPrefs;
import com.russoviller.cryogenic.cmod.api.CryoWindowOptions;

/**
 * Android side (game screen): the client style menu and the Cryo-Mode style. The settings go to
 * the shared prefs file, so the client side (inside Minecraft) reads them too; a message on the
 * "set" channel tells it to read again right away.
 */
public class DemoGame implements CryoGameMod {
    private static final String[] LAYOUTS = {"Dock", "List", "Grid", "Bar"};
    private static final String[] COLORS = {"Theme", "Blue", "Purple", "Green", "Red"};
    private static final int[][] PALETTE = {
        {0, 0}, {0xFF2F8CFF, 0xFF6FC3FF}, {0xFF8A5CFF, 0xFFE070FF}, {0xFF2FD27A, 0xFFB6F25A}, {0xFFFF4D6A, 0xFFFFA24D}
    };

    private CryoGameApi api;
    private CryoClientMenu menu;

    @Override
    public void onGameStart(CryoGameApi api) {
        this.api = api;
        menu = api.createClientMenu("Cryo", "Client Demo");
        CryoClientMenuPage hud = menu.page("hud", "HUD", "Info drawn by the client side", "chart");
        hud.toggle("hud.coords", "Coordinates", true)
            .toggle("hud.fps", "FPS", true)
            .toggle("hud.facing", "Direction", true)
            .slider("hud.size", "Text size", 10, 24, 14, " dp")
            .info("Drawn inside the game window on any version");
        menu.page("visual", "Visual", "Brightness", "eye")
            .toggle("fullbright", "Fullbright", false)
            .info("Changes the game gamma from the client side");
        menu.page("menu", "Cryo-Mode", "Style of the in-game menu", "palette")
            .choice("menu.layout", "Layout", LAYOUTS, 0)
            .choice("menu.color", "Color", COLORS, 0)
            .slider("menu.radius", "Corners", 6, 32, 20, " dp")
            .info("Open the Cryo-Mode menu to see it");
        menu.page("about", "About", "Client Demo 1.0", "info")
            .text("CryoMod API 4", "Android side: this menu and the Cryo-Mode style. Client side: runs inside Minecraft Java, reads the game with Mojang names and draws the HUD.");
        menu.setListener((key, value) -> {
            api.sendToClient("set", key);
            if (key.startsWith("menu.")) applyStyle();
        });
        applyStyle();
        api.addMenuItem("open", "Client Demo", null, this::openMenu);
        api.addClientListener("hello", (channel, message) -> api.log("Client side says: " + message));
    }

    private void openMenu() {
        CryoGameWindow w = api.openWindow(new CryoWindowOptions("menu").frameless(true).size(560, 300), menu.getView());
        menu.bindWindow(w);
    }

    private void applyStyle() {
        CryoModPrefs p = api.getPreferences();
        int layout = p.getInt("menu.layout", 0);
        int color = p.getInt("menu.color", 0);
        float radius = p.getFloat("menu.radius", 20f);
        if (layout == 0 && color == 0) {
            api.setMenuStyle(null);
            return;
        }
        CryoMenuStyle style = new CryoMenuStyle()
            .layout(layout)
            .cornerRadius(radius)
            .label("CLIENT DEMO");
        int[] c = PALETTE[Math.max(0, Math.min(color, PALETTE.length - 1))];
        if (c[0] != 0) style.colors(c[0], c[1]);
        api.setMenuStyle(style);
    }
}
