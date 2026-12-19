package com.russoviller.cryogenic.client.api;

/**
 * API 4: a module of the mod (declared in menu/menu.json or added by the Android side) was turned
 * on/off or one of its settings changed in the Cryo-Mode menu. Game thread.
 */
public interface CryoModuleListener {
    void onModuleChanged(String moduleId, boolean enabled);

    /** A setting of the module changed (value as text: "true", "0.75", "#FF00FF", "Blue"...). */
    default void onSettingChanged(String moduleId, String key, String value) {}
}
