package com.russoviller.cryogenic.client.bridge;

import com.russoviller.cryogenic.client.api.At;
import com.russoviller.cryogenic.client.api.CryoCallback;
import com.russoviller.cryogenic.client.api.CryoEntity;
import com.russoviller.cryogenic.client.api.CryoFetchCallback;
import com.russoviller.cryogenic.client.api.CryoHookCallback;
import com.russoviller.cryogenic.client.api.CryoPlayerListener;
import com.russoviller.cryogenic.client.api.Ref;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * Entities, player events (attack, damage, jump, landing, steps, entities hurt) and HTTP for the
 * client mods. Events come from one hook (MultiPlayerGameMode.attack) plus a look at the player
 * and the nearby entities on each tick, so they work on every version.
 */
final class World {
    static final World INSTANCE = new World();

    /** Pares (modo, listener) para saber de quem é o erro. */
    final List<Object[]> listeners = new CopyOnWriteArrayList<Object[]>();

    private boolean lastOnGround = true;
    private double lastY;
    private float lastFall, lastHealth = -1f;
    private int lastHurt;
    private double stepDist, lastStepX, lastStepZ;
    private boolean stepInit;
    private final Map<Object, Integer> hurtTimes = new IdentityHashMap<Object, Integer>();
    private final java.util.Set<String> broken = new java.util.HashSet<String>();

    private World() {}

    void install() {
        Bridge.addHook("bridge", "net.minecraft.client.multiplayer.MultiPlayerGameMode", "attack", null, At.HEAD, new CryoHookCallback() {
            @Override public void call(CryoCallback ci) {
                if (listeners.isEmpty()) return;
                Object target = ci.arg(1);
                if (target == null) return;
                CryoEntity e = entity(Ref.of(target), Bridge.camera.partialTick, null);
                for (Object[] l : listeners) {
                    try { ((CryoPlayerListener) l[1]).onAttack(e); } catch (Throwable t) { ((ClientImpl) l[0]).log("onAttack failed: " + t); }
                }
            }
        });
    }

    private static Ref mc() {
        return RefImpl.ofType(Bridge.minecraftClass).call("getInstance");
    }

    // ------------------------------------------------------------------ eventos (tick)

    void onTick() {
        if (listeners.isEmpty() || Bridge.minecraftClass == null) return;
        Ref player;
        try {
            player = mc().get("player");
        } catch (Throwable t) {
            return;
        }
        if (!player.exists()) {
            lastHealth = -1f;
            stepInit = false;
            hurtTimes.clear();
            return;
        }
        try {
            boolean onGround = player.get("onGround").asBoolean(true);
            double y = player.call("getY").asDouble(0);
            double x = player.call("getX").asDouble(0), z = player.call("getZ").asDouble(0);
            float fall = player.get("fallDistance").asFloat(0f);
            if (lastOnGround && !onGround && y > lastY + 0.05) fire(0, 0f, null);
            if (!lastOnGround && onGround) fire(1, lastFall, null);
            if (onGround) {
                if (stepInit) {
                    double dx = x - lastStepX, dz = z - lastStepZ;
                    double d = Math.sqrt(dx * dx + dz * dz);
                    if (d < 2.0) stepDist += d;
                    if (stepDist >= 1.0) {
                        stepDist = 0;
                        fire(2, 0f, null);
                    }
                }
            }
            stepInit = true;
            lastStepX = x;
            lastStepZ = z;
            lastOnGround = onGround;
            lastY = y;
            lastFall = fall;
            int hurt = player.get("hurtTime").asInt(0);
            float health = player.call("getHealth").asFloat(0f);
            if (hurt > lastHurt && hurt > 0) fire(3, lastHealth >= 0 ? Math.max(0f, lastHealth - health) : 0f, null);
            lastHurt = hurt;
            lastHealth = health;
        } catch (Throwable t) {
            if (broken.add("player")) Bridge.log("Player events not available: " + t);
        }
        if (!broken.contains("entities")) {
            try {
                Map<Object, Integer> seen = new IdentityHashMap<Object, Integer>();
                Ref level = mc().get("level");
                double px = player.call("getX").asDouble(0), py = player.call("getY").asDouble(0), pz = player.call("getZ").asDouble(0);
                for (Ref e : level.call("entitiesForRendering").list()) {
                    if (!e.has("hurtTime")) continue;
                    double dx = e.call("getX").asDouble(0) - px, dy = e.call("getY").asDouble(0) - py, dz = e.call("getZ").asDouble(0) - pz;
                    if (dx * dx + dy * dy + dz * dz > 48 * 48) continue;
                    int h = e.get("hurtTime").asInt(0);
                    Integer before = hurtTimes.get(e.raw());
                    if (h > 0 && (before == null ? h >= 9 : h > before)) fire(4, 0f, e);
                    seen.put(e.raw(), h);
                }
                hurtTimes.clear();
                hurtTimes.putAll(seen);
            } catch (Throwable t) {
                if (broken.add("entities")) Bridge.log("Entity events not available: " + t);
            }
        }
    }

    private void fire(int kind, float value, Ref entity) {
        CryoEntity e = entity == null ? null : entity(entity, 1f, null);
        for (Object[] l : listeners) {
            CryoPlayerListener p = (CryoPlayerListener) l[1];
            try {
                switch (kind) {
                    case 0: p.onJump(); break;
                    case 1: p.onLand(value); break;
                    case 2: p.onStep(); break;
                    case 3: p.onHurt(value); break;
                    default: p.onEntityHurt(e);
                }
            } catch (Throwable t) {
                ((ClientImpl) l[0]).log("player listener failed: " + t);
            }
        }
    }

    // ------------------------------------------------------------------ entidades

    CryoEntity entity(Ref e, float partial, Object self) {
        if (!e.exists()) return null;
        double x = e.call("getX").asDouble(0), y = e.call("getY").asDouble(0), z = e.call("getZ").asDouble(0);
        try {
            //posição suavizada do quadro (igual ao modelo desenhado)
            double xo = e.get("xo").asDouble(x), yo = e.get("yo").asDouble(y), zo = e.get("zo").asDouble(z);
            x = xo + (x - xo) * partial;
            y = yo + (y - yo) * partial;
            z = zo + (z - zo) * partial;
        } catch (Throwable ignored) {}
        String uuid = "";
        try { uuid = String.valueOf(e.call("getUUID").raw()); } catch (Throwable ignored) {}
        String type = "";
        try { type = Stats.INSTANCE.registryId(e.call("getType"), "ENTITY_TYPE"); } catch (Throwable ignored) {}
        String name = "";
        try { name = e.call("getName").asString(); } catch (Throwable ignored) {}
        float w = 0.6f, h = 1.8f;
        try {
            w = e.call("getBbWidth").asFloat(w);
            h = e.call("getBbHeight").asFloat(h);
        } catch (Throwable ignored) {}
        boolean living = e.has("getHealth");
        float hp = 0f, max = 0f, body = 0f;
        int hurt = 0;
        if (living) {
            try {
                hp = e.call("getHealth").asFloat(0f);
                max = e.call("getMaxHealth").asFloat(0f);
                hurt = e.get("hurtTime").asInt(0);
                body = e.get("yBodyRot").asFloat(0f);
            } catch (Throwable ignored) {}
        }
        boolean onGround = false;
        try { onGround = e.get("onGround").asBoolean(false); } catch (Throwable ignored) {}
        boolean player = e.is("net.minecraft.world.entity.player.Player");
        Object me = self;
        if (me == null) {
            try { me = mc().get("player").raw(); } catch (Throwable ignored) {}
        }
        return new CryoEntity(e, uuid, type, name == null ? "" : name, x, y, z, w, h, hp, max, hurt, player, e.raw() == me, onGround, body);
    }

    CryoEntity self() {
        try {
            Ref p = mc().get("player");
            return p.exists() ? entity(p, Bridge.camera.partialTick, p.raw()) : null;
        } catch (Throwable t) {
            return null;
        }
    }

    CryoEntity target() {
        try {
            Ref minecraft = mc();
            Ref t = minecraft.has("crosshairPickEntity") ? minecraft.get("crosshairPickEntity") : RefImpl.EMPTY;
            if (!t.exists()) {
                Ref hit = minecraft.get("hitResult");
                if (hit.exists() && hit.is("net.minecraft.world.phys.EntityHitResult")) t = hit.call("getEntity");
            }
            return t.exists() ? entity(t, Bridge.camera.partialTick, null) : null;
        } catch (Throwable e) {
            return null;
        }
    }

    List<CryoEntity> entities(double radius) {
        List<CryoEntity> out = new ArrayList<CryoEntity>();
        try {
            Ref minecraft = mc();
            Ref player = minecraft.get("player");
            if (!player.exists()) return out;
            final double px = player.call("getX").asDouble(0), py = player.call("getY").asDouble(0), pz = player.call("getZ").asDouble(0);
            double r2 = radius * radius;
            float partial = Bridge.camera.partialTick;
            for (Ref e : minecraft.get("level").call("entitiesForRendering").list()) {
                double dx = e.call("getX").asDouble(0) - px, dy = e.call("getY").asDouble(0) - py, dz = e.call("getZ").asDouble(0) - pz;
                if (dx * dx + dy * dy + dz * dz > r2) continue;
                out.add(entity(e, partial, player.raw()));
                if (out.size() >= 256) break;
            }
            Collections.sort(out, new Comparator<CryoEntity>() {
                @Override public int compare(CryoEntity a, CryoEntity b) {
                    return Double.compare(a.distanceTo(px, py, pz), b.distanceTo(px, py, pz));
                }
            });
        } catch (Throwable t) {
            Bridge.log("entities failed: " + t);
        }
        return out;
    }

    // ------------------------------------------------------------------ internet

    private final ExecutorService http = Executors.newFixedThreadPool(2, new ThreadFactory() {
        @Override public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "CryoBridge-http");
            t.setDaemon(true);
            return t;
        }
    });

    void request(final ClientImpl owner, final String url, final String method, final String type, final String body, final CryoFetchCallback cb) {
        if (url == null || !(url.startsWith("https://") || url.startsWith("http://"))) throw new IllegalArgumentException("only http(s) urls");
        http.execute(new Runnable() {
            @Override public void run() {
                int status = 0;
                String text = "";
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(15000);
                    c.setRequestMethod(method);
                    c.setRequestProperty("User-Agent", "CryogenicLauncher-CryoMod/" + owner.getModId());
                    if (body != null) {
                        c.setDoOutput(true);
                        c.setRequestProperty("Content-Type", type == null ? "application/json" : type);
                        OutputStream o = c.getOutputStream();
                        o.write(body.getBytes(StandardCharsets.UTF_8));
                        o.close();
                    }
                    status = c.getResponseCode();
                    InputStream in = status >= 400 ? c.getErrorStream() : c.getInputStream();
                    if (in != null) {
                        ByteArrayOutputStream buf = new ByteArrayOutputStream();
                        byte[] b = new byte[8192];
                        int n;
                        while ((n = in.read(b)) > 0) {
                            buf.write(b, 0, n);
                            if (buf.size() > 2 * 1024 * 1024) throw new java.io.IOException("response too big");
                        }
                        in.close();
                        text = new String(buf.toByteArray(), StandardCharsets.UTF_8);
                    }
                } catch (Throwable t) {
                    owner.log("HTTP " + method + " " + url + " failed: " + t);
                }
                final int st = status;
                final String res = text;
                Runnable done = new Runnable() {
                    @Override public void run() {
                        try { cb.onResult(st >= 200 && st < 300, st, res); } catch (Throwable t) { owner.log("fetch callback failed: " + t); }
                    }
                };
                if (Bridge.gameReady) Bridge.gameQueue.add(done);
                else done.run();
            }
        });
    }
}
