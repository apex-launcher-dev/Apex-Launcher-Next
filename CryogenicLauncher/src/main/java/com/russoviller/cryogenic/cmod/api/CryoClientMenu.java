package com.russoviller.cryogenic.cmod.api;

import android.graphics.Bitmap;
import android.view.View;

/**
 * API 4: ready-made "client" menu (like Lunar/Feather style mod menus): a brand title, a side list
 * of pages with icons and, for each page, a header and rows of controls (switches, sliders,
 * choices, buttons, info lines and your own Views).
 *
 * <p>Values are saved in the mod settings ({@link CryoModPrefs}) under the key of each control, so
 * they survive between games and the client side reads them too (CryoClient#getPreferences).
 * Create it with {@link CryoGameApi#createClientMenu}, put {@link #getView()} in a window
 * (frameless looks best) and call {@link #bindWindow} so the title bar drags and the X closes it.
 * Main thread.</p>
 *
 * <pre>
 * CryoClientMenu menu = api.createClientMenu("CMod", "Cryogenic X");
 * CryoClientMenuPage perf = menu.page("perf", "Performance", "Boost your FPS!", "bolt");
 * perf.toggle("ultraFps", "Ultra FPS mode", true);
 * perf.slider("renderDistance", "Render distance", 2, 32, 8, " chunks");
 * perf.info("Better performance in game!");
 * menu.setListener((key, value) -&gt; api.sendToClient("set", key + "=" + value));
 * CryoGameWindow w = api.openWindow(new CryoWindowOptions("menu").frameless(true).size(560, 300), menu.getView());
 * menu.bindWindow(w);
 * </pre>
 */
public interface CryoClientMenu {

    /** Built-in icon names you can use for pages and rows. */
    String[] ICONS = {"bolt", "shield", "music", "paw", "eye", "gear", "info", "star", "sword", "user",
        "world", "palette", "keyboard", "chart", "map", "cube", "heart", "clock", "bell", "target"};

    /** Main color (selected page, switches, sliders, links). Default: blue. */
    CryoClientMenu setAccent(int color);

    /**
     * Colors: background of the menu, background of the content panel, text. Alpha is used too
     * (e.g. 0xE6101820 for a 90% dark blue).
     */
    CryoClientMenu setColors(int background, int panel, int text);

    /** Corner radius in dp of the menu and of the inner panels (always rounded). */
    CryoClientMenu setCornerRadius(float dp);

    /** Width of the side list of pages in dp (default 150). */
    CryoClientMenu setSidebarWidth(int dp);

    /** Adds a page (side list entry). icon: a name from {@link #ICONS} or null. */
    CryoClientMenuPage page(String id, String title, String subtitle, String icon);

    /** Same, with your own icon. */
    CryoClientMenuPage page(String id, String title, String subtitle, Bitmap icon);

    /** The page with this id, or null. */
    CryoClientMenuPage getPage(String id);

    /** Shows a page. */
    void select(String pageId);

    /** Receives every change made in the menu. */
    CryoClientMenu setListener(CryoMenuListener listener);

    /** The menu View (create once, reuse). */
    View getView();

    /** Title bar drags the window and the X closes it. */
    void bindWindow(CryoGameWindow window);

    /** Called when the X is tapped (in addition to closing a bound window). */
    void setOnClose(Runnable action);
}
