package com.russoviller.cryogenic.client.api;

/**
 * API 4: a layer drawn by the Launcher over the game. Build a frame with the draw methods and
 * call {@link #commit()}: the layer shows that frame until the next commit (or {@link #clear()}).
 *
 * <p>Positions are normalized: x 0..1 from the left, y 0..1 from the top of the game window (use
 * {@link CryoCamera#project} to place things on world positions). Sizes (line width, text size,
 * radius of circles in dp) are in dp of the phone screen. Colors are ARGB (0xAARRGGBB).
 * Any thread.</p>
 */
public interface CryoCanvas {
    CryoCanvas line(float x1, float y1, float x2, float y2, int color, float widthDp);

    /** Rectangle outline (widthDp &gt; 0) or filled (widthDp = 0), with round corners (radiusDp). */
    CryoCanvas rect(float x, float y, float w, float h, int color, float widthDp, float radiusDp);

    /** Circle with a radius in dp, outline (widthDp &gt; 0) or filled (widthDp = 0). */
    CryoCanvas circle(float x, float y, float radiusDp, int color, float widthDp);

    /**
     * Text with its top-left (align 0), top-center (1) or top-right (2) at x,y. Bold with a soft
     * shadow. "\n" starts a new line (use it for HUD blocks: the line height follows the size).
     */
    CryoCanvas text(float x, float y, String text, float sizeDp, int color, int align);

    /** Polyline through the points {x0, y0, x1, y1, ...} (trails, shapes). */
    CryoCanvas path(float[] points, int color, float widthDp, boolean closed);

    /**
     * Icon of a game item (e.g. "minecraft:diamond_sword", "diamond_helmet") with its top-left at
     * x,y and a size in dp. The Launcher takes the texture from the game files (vanilla and the
     * jars in the mods folder). Pixel art stays sharp.
     */
    CryoCanvas item(float x, float y, String itemId, float sizeDp);

    /**
     * A PNG of the mod (from "assets/" or "menu/" inside the .cmod, e.g. "logo.png") with its
     * top-left at x,y and a size in dp (heightDp 0 keeps the aspect ratio).
     */
    CryoCanvas image(float x, float y, String name, float widthDp, float heightDp);

    /**
     * Same as {@link #image} plus a rotation in degrees around the image center and an opacity
     * (0..1): spinning halos, flapping wings, fading particles. x,y is the CENTER here.
     */
    CryoCanvas image(float x, float y, String name, float widthDp, float heightDp, float rotation, float alpha);

    // ------------------------------------------------------------------ world (3D) drawing
    // Positions in world blocks, projected with the camera of the last frame (call these inside
    // CryoClient#onFrame). Drawn over the game: blocks do not hide them. Parts behind the camera
    // are cut. Sizes of images/items in blocks follow the distance (like a real object).

    /** Line between two world points. */
    CryoCanvas line3d(double x1, double y1, double z1, double x2, double y2, double z2, int color, float widthDp);

    /** Flat circle on the ground (jump circles, auras, rings). */
    CryoCanvas ring3d(double x, double y, double z, double radius, int color, float widthDp);

    /**
     * Trail through world points {x0,y0,z0, x1,y1,z1, ...}: color and width go from the first
     * point (head) to the last (tail), so it can fade out.
     */
    CryoCanvas trail3d(double[] points, int headColor, int tailColor, float headWidthDp, float tailWidthDp);

    /** Box outline (hit boxes): min and max corners. */
    CryoCanvas box3d(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, int color, float widthDp);

    /** Text facing the camera at a world point (centered). */
    CryoCanvas text3d(double x, double y, double z, String text, float sizeDp, int color);

    /** A dot (particle) at a world point, radius in blocks. */
    CryoCanvas dot3d(double x, double y, double z, double radius, int color);

    /** PNG of the mod facing the camera, centered at a world point, size in blocks (cosmetics, particles). */
    CryoCanvas image3d(double x, double y, double z, String name, double sizeBlocks, float rotation, float alpha);

    /** Game item icon facing the camera at a world point, size in blocks. */
    CryoCanvas item3d(double x, double y, double z, String itemId, double sizeBlocks);

    /** Sends the frame built since the last commit. */
    void commit();

    /** Empties the layer on screen. */
    void clear();

    /** Hides/shows the whole layer without losing it. */
    void setVisible(boolean visible);
}
