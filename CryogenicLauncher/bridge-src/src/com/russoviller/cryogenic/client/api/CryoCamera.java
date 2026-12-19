package com.russoviller.cryogenic.client.api;

/**
 * API 4: camera of the last rendered frame. Screen positions are normalized: 0..1 from the left
 * and from the top of the game window, the same space used by {@link CryoCanvas}.
 */
public interface CryoCamera {
    /** False until the first world frame. */
    boolean isValid();

    double getX();
    double getY();
    double getZ();

    /** Horizontal rotation in degrees (Minecraft yRot). */
    float getYaw();

    /** Vertical rotation in degrees (Minecraft xRot, positive = looking down). */
    float getPitch();

    /** Vertical field of view in degrees of this frame (with sprint/zoom effects). */
    float getFov();

    /** Game window width/height in pixels. */
    int getWindowWidth();
    int getWindowHeight();

    /** Partial tick of this frame (0..1), to interpolate entity positions. */
    float getPartialTick();

    /**
     * Projects a world position to the screen: {x, y, depth} with x/y normalized (0..1), or null
     * when the point is behind the camera.
     */
    float[] project(double x, double y, double z);
}
