package com.russoviller.cryogenic.cmod.api;

/**
 * API 4: look of the Cryo-Mode menu (the in-game menu) and of its panels. Applied with
 * {@link CryoGameApi#setMenuStyle}; null fields/0 colors keep the Launcher value. Setters chain.
 *
 * <pre>
 * api.setMenuStyle(new CryoMenuStyle()
 *     .layout(CryoMenuStyle.LAYOUT_LIST)
 *     .colors(0xFF2D8CFF, 0xFF7B5CFF)
 *     .background(0xF0101722, 0xFF0B111A)
 *     .label("CMOD"));
 * </pre>
 */
public final class CryoMenuStyle {
    /** The Launcher dock (bottom center with two wings). */
    public static final int LAYOUT_DOCK = 0;
    /** Side list: one column of buttons with names on the left of the screen. */
    public static final int LAYOUT_LIST = 1;
    /** Grid of tiles in the center of the screen. */
    public static final int LAYOUT_GRID = 2;
    /** Compact bar of round buttons at the bottom. */
    public static final int LAYOUT_BAR = 3;
    /** Panel with tabs and a grid of cards with Enabled/Disabled buttons (mod menu style). */
    public static final int LAYOUT_CARDS = 4;
    /** Panel with a side bar (brand, pages) and module cards with descriptions. */
    public static final int LAYOUT_SIDEBAR = 5;
    /** One column panel per category, side by side (click GUI style). */
    public static final int LAYOUT_COLUMNS = 6;

    public int layout = LAYOUT_DOCK;
    /** Main and second accent (ARGB, 0 = theme). */
    public int accent;
    public int accent2;
    /** Panel/menu background top and bottom (ARGB, 0 = theme). */
    public int backgroundTop;
    public int backgroundBottom;
    /** Text color (0 = theme). */
    public int text;
    /** Corner radius of the menu and panels in dp (-1 = default). Always rounded. */
    public float cornerRadiusDp = -1f;
    /** Text instead of "CRYO-MODE" (null = default). */
    public String label;
    /** Darkness of the game behind the menu, 0..1 (-1 = default). */
    public float scrim = -1f;
    /** Shows the names under the buttons (list and grid always show them). */
    public boolean showLabels = true;

    public CryoMenuStyle layout(int layout) { this.layout = layout; return this; }
    public CryoMenuStyle colors(int accent, int accent2) { this.accent = accent; this.accent2 = accent2; return this; }
    public CryoMenuStyle background(int top, int bottom) { this.backgroundTop = top; this.backgroundBottom = bottom; return this; }
    public CryoMenuStyle text(int color) { this.text = color; return this; }
    public CryoMenuStyle cornerRadius(float dp) { this.cornerRadiusDp = dp; return this; }
    public CryoMenuStyle label(String label) { this.label = label; return this; }
    public CryoMenuStyle scrim(float value) { this.scrim = value; return this; }
    public CryoMenuStyle showLabels(boolean value) { this.showLabels = value; return this; }
}
