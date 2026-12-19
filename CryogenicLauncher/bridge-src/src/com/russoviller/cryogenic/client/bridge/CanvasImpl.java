package com.russoviller.cryogenic.client.bridge;

import com.russoviller.cryogenic.client.api.CryoCanvas;

/**
 * Drawing layer: builds a compact list of operations sent to the Launcher on commit.
 * Ops separated by ';', fields by ','; text is escaped (\; \, \\).
 */
final class CanvasImpl implements CryoCanvas {
    private static final int MAX_OPS = 4000;
    private final String modId;
    private final String layer;
    private final StringBuilder ops = new StringBuilder(1024);
    private int count;

    CanvasImpl(String modId, String layer) {
        this.modId = modId;
        this.layer = layer;
    }

    private StringBuilder op(char kind) {
        if (ops.length() > 0) ops.append(';');
        count++;
        return ops.append(kind);
    }

    private static void num(StringBuilder sb, float v) {
        sb.append(',');
        if (v == (int) v) sb.append((int) v);
        else sb.append(Math.round(v * 10000f) / 10000f);
    }

    private static void hex(StringBuilder sb, int color) {
        sb.append(',').append(Integer.toHexString(color));
    }

    @Override
    public synchronized CryoCanvas line(float x1, float y1, float x2, float y2, int color, float widthDp) {
        if (count >= MAX_OPS) return this;
        StringBuilder sb = op('L');
        num(sb, x1); num(sb, y1); num(sb, x2); num(sb, y2); hex(sb, color); num(sb, widthDp);
        return this;
    }

    @Override
    public synchronized CryoCanvas rect(float x, float y, float w, float h, int color, float widthDp, float radiusDp) {
        if (count >= MAX_OPS) return this;
        StringBuilder sb = op('R');
        num(sb, x); num(sb, y); num(sb, w); num(sb, h); hex(sb, color); num(sb, widthDp); num(sb, radiusDp);
        return this;
    }

    @Override
    public synchronized CryoCanvas circle(float x, float y, float radiusDp, int color, float widthDp) {
        if (count >= MAX_OPS) return this;
        StringBuilder sb = op('C');
        num(sb, x); num(sb, y); num(sb, radiusDp); hex(sb, color); num(sb, widthDp);
        return this;
    }

    @Override
    public synchronized CryoCanvas text(float x, float y, String text, float sizeDp, int color, int align) {
        if (count >= MAX_OPS || text == null) return this;
        StringBuilder sb = op('T');
        num(sb, x); num(sb, y); num(sb, sizeDp); hex(sb, color); num(sb, align);
        sb.append(',');
        for (int i = 0; i < text.length() && i < 300; i++) {
            char c = text.charAt(i);
            if (c == ';' || c == ',' || c == '\\') sb.append('\\');
            sb.append(c);
        }
        return this;
    }

    @Override
    public synchronized CryoCanvas path(float[] points, int color, float widthDp, boolean closed) {
        if (count >= MAX_OPS || points == null || points.length < 4) return this;
        StringBuilder sb = op('P');
        hex(sb, color); num(sb, widthDp); num(sb, closed ? 1 : 0);
        int n = Math.min(points.length, 2000) & ~1;
        for (int i = 0; i < n; i++) num(sb, points[i]);
        return this;
    }

    private static void str(StringBuilder sb, String text, int max) {
        sb.append(',');
        for (int i = 0; i < text.length() && i < max; i++) {
            char c = text.charAt(i);
            if (c == ';' || c == ',' || c == '\\') sb.append('\\');
            sb.append(c);
        }
    }

    @Override
    public synchronized CryoCanvas item(float x, float y, String itemId, float sizeDp) {
        if (count >= MAX_OPS || itemId == null || itemId.isEmpty()) return this;
        StringBuilder sb = op('I');
        num(sb, x); num(sb, y); num(sb, sizeDp);
        str(sb, itemId, 200);
        return this;
    }

    @Override
    public synchronized CryoCanvas image(float x, float y, String name, float widthDp, float heightDp) {
        if (count >= MAX_OPS || name == null || name.isEmpty()) return this;
        StringBuilder sb = op('G');
        num(sb, x); num(sb, y); num(sb, widthDp); num(sb, heightDp);
        str(sb, name, 200);
        return this;
    }

    @Override
    public synchronized CryoCanvas image(float x, float y, String name, float widthDp, float heightDp, float rotation, float alpha) {
        if (count >= MAX_OPS || name == null || name.isEmpty() || alpha <= 0f) return this;
        StringBuilder sb = op('H');
        num(sb, x); num(sb, y); num(sb, widthDp); num(sb, heightDp); num(sb, rotation); num(sb, Math.min(1f, alpha));
        str(sb, name, 200);
        return this;
    }

    // ------------------------------------------------------------------ mundo (3D)

    private static CameraImpl cam() {
        return Bridge.camera;
    }

    /** Altura na tela (fração da altura) de um tamanho em blocos a uma distância. */
    private static float screenSize(double blocks, double depth) {
        double tan = Math.tan(Math.toRadians(cam().fov) / 2.0);
        return (float) (blocks / (depth * tan) * 0.5);
    }

    @Override
    public synchronized CryoCanvas line3d(double x1, double y1, double z1, double x2, double y2, double z2, int color, float widthDp) {
        float[] seg = clip(x1, y1, z1, x2, y2, z2);
        if (seg != null) line(seg[0], seg[1], seg[2], seg[3], color, widthDp);
        return this;
    }

    /** Projeta um segmento cortando a parte atrás da câmera. null = todo atrás. */
    private static float[] clip(double x1, double y1, double z1, double x2, double y2, double z2) {
        CameraImpl c = cam();
        double d1 = c.depthOf(x1, y1, z1), d2 = c.depthOf(x2, y2, z2);
        final double near = 0.06;
        if (d1 < near && d2 < near) return null;
        if (d1 < near) {
            double t = (near - d1) / (d2 - d1);
            x1 += (x2 - x1) * t; y1 += (y2 - y1) * t; z1 += (z2 - z1) * t;
        } else if (d2 < near) {
            double t = (near - d2) / (d1 - d2);
            x2 += (x1 - x2) * t; y2 += (y1 - y2) * t; z2 += (z1 - z2) * t;
        }
        float[] a = c.project(x1, y1, z1), b = c.project(x2, y2, z2);
        if (a == null || b == null) return null;
        //muito fora da tela: corta (evita linhas gigantes)
        if (Math.abs(a[0]) > 50 || Math.abs(a[1]) > 50 || Math.abs(b[0]) > 50 || Math.abs(b[1]) > 50) return null;
        return new float[]{a[0], a[1], b[0], b[1]};
    }

    @Override
    public synchronized CryoCanvas ring3d(double x, double y, double z, double radius, int color, float widthDp) {
        int n = 48;
        double px = x + radius, pz = z;
        for (int i = 1; i <= n; i++) {
            double a = Math.PI * 2 * i / n;
            double qx = x + Math.cos(a) * radius, qz = z + Math.sin(a) * radius;
            line3d(px, y, pz, qx, y, qz, color, widthDp);
            px = qx;
            pz = qz;
        }
        return this;
    }

    private static int mix(int c1, int c2, float t) {
        int a = (int) (((c1 >>> 24) & 255) + ((((c2 >>> 24) & 255) - ((c1 >>> 24) & 255)) * t));
        int r = (int) (((c1 >> 16) & 255) + ((((c2 >> 16) & 255) - ((c1 >> 16) & 255)) * t));
        int g = (int) (((c1 >> 8) & 255) + ((((c2 >> 8) & 255) - ((c1 >> 8) & 255)) * t));
        int b = (int) ((c1 & 255) + (((c2 & 255) - (c1 & 255)) * t));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    @Override
    public synchronized CryoCanvas trail3d(double[] p, int headColor, int tailColor, float headWidthDp, float tailWidthDp) {
        if (p == null || p.length < 6) return this;
        int n = Math.min(p.length / 3, 512);
        for (int i = 0; i + 1 < n; i++) {
            float t = n <= 2 ? 0f : i / (float) (n - 2);
            line3d(p[i * 3], p[i * 3 + 1], p[i * 3 + 2], p[i * 3 + 3], p[i * 3 + 4], p[i * 3 + 5],
                mix(headColor, tailColor, t), headWidthDp + (tailWidthDp - headWidthDp) * t);
        }
        return this;
    }

    @Override
    public synchronized CryoCanvas box3d(double x0, double y0, double z0, double x1, double y1, double z1, int color, float w) {
        line3d(x0, y0, z0, x1, y0, z0, color, w); line3d(x1, y0, z0, x1, y0, z1, color, w);
        line3d(x1, y0, z1, x0, y0, z1, color, w); line3d(x0, y0, z1, x0, y0, z0, color, w);
        line3d(x0, y1, z0, x1, y1, z0, color, w); line3d(x1, y1, z0, x1, y1, z1, color, w);
        line3d(x1, y1, z1, x0, y1, z1, color, w); line3d(x0, y1, z1, x0, y1, z0, color, w);
        line3d(x0, y0, z0, x0, y1, z0, color, w); line3d(x1, y0, z0, x1, y1, z0, color, w);
        line3d(x1, y0, z1, x1, y1, z1, color, w); line3d(x0, y0, z1, x0, y1, z1, color, w);
        return this;
    }

    private static float[] point(double x, double y, double z) {
        float[] p = cam().project(x, y, z);
        if (p == null || p[0] < -0.5f || p[0] > 1.5f || p[1] < -0.5f || p[1] > 1.5f) return null;
        return p;
    }

    @Override
    public synchronized CryoCanvas text3d(double x, double y, double z, String text, float sizeDp, int color) {
        float[] p = point(x, y, z);
        if (p != null) text(p[0], p[1], text, sizeDp, color, 1);
        return this;
    }

    @Override
    public synchronized CryoCanvas dot3d(double x, double y, double z, double radius, int color) {
        float[] p = point(x, y, z);
        if (p == null || count >= MAX_OPS) return this;
        StringBuilder sb = op('O');
        num(sb, p[0]); num(sb, p[1]); num(sb, screenSize(radius, p[2])); hex(sb, color);
        return this;
    }

    @Override
    public synchronized CryoCanvas image3d(double x, double y, double z, String name, double size, float rotation, float alpha) {
        float[] p = point(x, y, z);
        if (p == null || count >= MAX_OPS || name == null || name.isEmpty() || alpha <= 0f) return this;
        StringBuilder sb = op('W');
        num(sb, p[0]); num(sb, p[1]); num(sb, screenSize(size, p[2])); num(sb, rotation); num(sb, Math.min(1f, alpha));
        str(sb, name, 200);
        return this;
    }

    @Override
    public synchronized CryoCanvas item3d(double x, double y, double z, String itemId, double size) {
        float[] p = point(x, y, z);
        if (p == null || count >= MAX_OPS || itemId == null || itemId.isEmpty()) return this;
        StringBuilder sb = op('J');
        num(sb, p[0]); num(sb, p[1]); num(sb, screenSize(size, p[2]));
        str(sb, itemId, 200);
        return this;
    }

    @Override
    public synchronized void commit() {
        String frame = ops.toString();
        ops.setLength(0);
        count = 0;
        if (Bridge.link != null) Bridge.link.sendFrame(modId, layer, frame);
    }

    @Override
    public synchronized void clear() {
        ops.setLength(0);
        count = 0;
        if (Bridge.link != null) Bridge.link.sendFrame(modId, layer, "");
    }

    @Override
    public void setVisible(boolean visible) {
        if (Bridge.link != null) Bridge.link.sendLayerVisible(modId, layer, visible);
    }

    /** For tests. */
    synchronized String pending() {
        return ops.toString();
    }
}
