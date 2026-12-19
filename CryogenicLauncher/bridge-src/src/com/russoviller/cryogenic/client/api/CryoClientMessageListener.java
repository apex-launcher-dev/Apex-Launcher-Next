package com.russoviller.cryogenic.client.api;

/** API 4: message from the Android side of the mod. */
public interface CryoClientMessageListener {
    void onMessage(String channel, String message);
}
