package com.russoviller.cryogenic.cmod.api;

/**
 * API 4: a module of a menu skin (a button of the Cryo-Mode menu that turns a feature on/off and
 * has settings): declared in menu/menu.json or added with {@link CryoGameApi#addModule}.
 * The state is saved in the mod settings (keys "module.&lt;id&gt;" and "module.&lt;id&gt;.&lt;setting&gt;"),
 * so the launcher side, the game side and the client side (inside Minecraft) all see it.
 */
public interface CryoModule {
    String getId();

    /** Id of the mod that declared it. */
    String getModId();

    String getName();

    boolean isEnabled();

    /** Turns it on/off (as if tapped in the menu): listeners and the client side are told. */
    void setEnabled(boolean enabled);

    /** Value of a setting as text ("true", "0.75", "#FF33AAFF", "Blue"), or def. */
    String getSetting(String key, String def);

    /** Changes a setting (as if changed in the menu). */
    void setSetting(String key, String value);
}
