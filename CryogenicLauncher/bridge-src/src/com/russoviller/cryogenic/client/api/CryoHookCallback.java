package com.russoviller.cryogenic.client.api;

/** API 4: code run by a hook. Runs on the thread that called the game method. */
public interface CryoHookCallback {
    void call(CryoCallback callback) throws Exception;
}
