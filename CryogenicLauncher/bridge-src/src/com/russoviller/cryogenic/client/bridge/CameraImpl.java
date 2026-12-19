package com.russoviller.cryogenic.client.bridge;

import com.russoviller.cryogenic.client.api.CryoCamera;
import com.russoviller.cryogenic.client.api.Ref;

/** Camera of the last frame, captured at the end of Camera.setup (render thread). */
final class CameraImpl implements CryoCamera {
    volatile boolean hasCapture;
    volatile boolean validFrame;
    volatile double x, y, z;
    volatile float yaw, pitch;
    volatile float fov = 70f;
    volatile float partialTick;
    volatile int width = 854, height = 480;
    private int errors;

    void capture(Object camera, Object[] args) {
        try {
            Ref cam = Ref.of(camera);
            Ref pos = cam.get("position");
            x = pos.get("x").asDouble(0);
            y = pos.get("y").asDouble(0);
            z = pos.get("z").asDouble(0);
            yaw = cam.get("yRot").asFloat(0);
            pitch = cam.get("xRot").asFloat(0);
            for (int i = args.length - 1; i >= 0; i--) {
                if (args[i] instanceof Float) {
                    partialTick = (Float) args[i];
                    break;
                }
                //26.x: update(DeltaTracker)
                if (args[i] != null && !(args[i] instanceof Boolean) && !(args[i] instanceof Number)) {
                    try {
                        Ref dt = Ref.of(args[i]);
                        if (dt.has("getGameTimeDeltaPartialTick")) {
                            partialTick = dt.call("getGameTimeDeltaPartialTick", true).asFloat(partialTick);
                            break;
                        }
                    } catch (Throwable ignored) {}
                }
            }
            hasCapture = true;
        } catch (Throwable t) {
            if (++errors <= 3) Bridge.log("Camera capture failed: " + t);
        }
    }

    void readWindow(Object minecraft) {
        try {
            Ref w = Ref.of(minecraft).call("getWindow");
            int ww = w.call("getWidth").asInt(0);
            int wh = w.call("getHeight").asInt(0);
            if (ww > 0 && wh > 0) {
                width = ww;
                height = wh;
            }
        } catch (Throwable ignored) {}
    }

    @Override public boolean isValid() { return validFrame; }
    @Override public double getX() { return x; }
    @Override public double getY() { return y; }
    @Override public double getZ() { return z; }
    @Override public float getYaw() { return yaw; }
    @Override public float getPitch() { return pitch; }
    @Override public float getFov() { return fov; }
    @Override public int getWindowWidth() { return width; }
    @Override public int getWindowHeight() { return height; }
    @Override public float getPartialTick() { return partialTick; }

    /** Distância ao longo da direção da câmera (negativa = atrás). */
    double depthOf(double px, double py, double pz) {
        double ry = Math.toRadians(yaw), rp = Math.toRadians(pitch);
        double cp = Math.cos(rp);
        return (px - x) * (-Math.sin(ry) * cp) + (py - y) * (-Math.sin(rp)) + (pz - z) * (Math.cos(ry) * cp);
    }

    @Override
    public float[] project(double px, double py, double pz) {
        double dx = px - x, dy = py - y, dz = pz - z;
        double ry = Math.toRadians(yaw), rp = Math.toRadians(pitch);
        double sy = Math.sin(ry), cy = Math.cos(ry), sp = Math.sin(rp), cp = Math.cos(rp);
        //frente, direita e cima da câmera do Minecraft (yaw 0 = olhando para +Z)
        double fx = -sy * cp, fy = -sp, fz = cy * cp;
        double rx = -cy, rz = -sy;              // direita (ry = 0)
        double ux = -sy * sp, uy = cp, uz = cy * sp; // cima = direita x frente
        double depth = dx * fx + dy * fy + dz * fz;
        if (depth < 0.05) return null;
        double sx = dx * rx + dz * rz;
        double su = dx * ux + dy * uy + dz * uz;
        double tan = Math.tan(Math.toRadians(fov) / 2.0);
        double aspect = height > 0 ? (double) width / height : 16.0 / 9.0;
        float nx = (float) (0.5 + sx / (depth * tan * aspect) * 0.5);
        float ny = (float) (0.5 - su / (depth * tan) * 0.5);
        return new float[]{nx, ny, (float) depth};
    }
}
