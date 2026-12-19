package com.russoviller.cryogenic.cmod.api;

/** API 4: message sent by the client side of the mod (inside Minecraft Java). Main thread. */
public interface CryoClientListener {
    void onClientMessage(String channel, String message);
}
