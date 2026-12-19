package com.russoviller.cryogenic.client.api;

import java.util.Set;

/** API 4: the mod settings file shared with the Android side (launcher and game screen). */
public interface CryoClientPrefs {
    String getString(String key, String def);
    int getInt(String key, int def);
    float getFloat(String key, float def);
    boolean getBoolean(String key, boolean def);
    void putString(String key, String value);
    void putInt(String key, int value);
    void putFloat(String key, float value);
    void putBoolean(String key, boolean value);
    boolean contains(String key);
    Set<String> keys();
}
