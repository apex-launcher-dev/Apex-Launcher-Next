package com.russoviller.cryogenic.cmod.api;

/**
 * API 4: a control of a {@link CryoClientMenu} changed. value is a Boolean (toggle), a Float
 * (slider), an Integer index (choice) or null (button). Main thread.
 */
public interface CryoMenuListener {
    void onChange(String key, Object value);
}
