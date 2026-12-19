package com.russoviller.cryogenic.cmod.api;

/** API 4: a module of this mod was turned on/off or one of its settings changed. Main thread. */
public interface CryoModuleListener {
    void onModuleChanged(CryoModule module, boolean enabled);

    default void onSettingChanged(CryoModule module, String key, String value) {}
}
