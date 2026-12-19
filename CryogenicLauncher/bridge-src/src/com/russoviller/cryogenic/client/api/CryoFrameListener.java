package com.russoviller.cryogenic.client.api;

/** API 4: called after each rendered frame. */
public interface CryoFrameListener {
    /** @param camera camera of this frame (position, rotation, projection) */
    void onFrame(CryoCamera camera);
}
