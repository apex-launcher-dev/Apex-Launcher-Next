package com.russoviller.cryogenic.client.bridge;

import com.russoviller.cryogenic.client.api.At;
import com.russoviller.cryogenic.client.api.CryoCallback;
import com.russoviller.cryogenic.client.api.CryoEffect;
import com.russoviller.cryogenic.client.api.CryoGameStats;
import com.russoviller.cryogenic.client.api.CryoHookCallback;
import com.russoviller.cryogenic.client.api.CryoItem;
import com.russoviller.cryogenic.client.api.Ref;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Ready-made game info ({@link CryoGameStats}), read on the game thread at the end of each frame.
 * Cheap things (keys, position) every frame; items, effects, biome and time a few times per second.
 * Each piece is read on its own: if a version does not have it, only that piece stays empty (and
 * stops being tried, so a missing method never costs an exception per frame).
 *
 * <p>When the Launcher asks (config "stats=1"), the values go to it as "S" lines (only what changed,
 * at most ~30 per second): the HUD widgets of the menu skins are drawn from them.</p>
 */
final class Stats implements CryoGameStats {
    static final Stats INSTANCE = new Stats();

    private static final String[] KEY_NAMES = {KEY_FORWARD, KEY_BACK, KEY_LEFT, KEY_RIGHT, KEY_JUMP, KEY_SNEAK, KEY_SPRINT, KEY_ATTACK, KEY_USE};
    private static final String[] KEY_FIELDS = {"keyUp", "keyDown", "keyLeft", "keyRight", "keyJump", "keyShift", "keySprint", "keyAttack", "keyUse"};
    private static final String[] ARMOR_SLOTS = {"HEAD", "CHEST", "LEGS", "FEET"};

    private volatile boolean inWorld;
    private volatile double x, y, z, speed;
    private volatile float yaw, pitch, health, maxHealth;
    private volatile int fps, food, armorPoints, xpLevel, ping, keys;
    private volatile List<CryoItem> armor = Collections.nCopies(4, CryoItem.EMPTY);
    private volatile CryoItem mainHand = CryoItem.EMPTY, offHand = CryoItem.EMPTY;
    private volatile List<CryoEffect> effects = Collections.emptyList();
    private volatile String biome = "", dimension = "", server = "";
    private volatile long dayTime;

    /** Clicks of the last second (ring of timestamps). */
    private final long[] leftClicks = new long[128];
    private final long[] rightClicks = new long[128];
    private int leftHead, rightHead;
    private boolean lastAttackDown, lastUseDown;
    private long lastHookClick;

    private final Set<String> broken = new HashSet<String>();
    private long lastSlow, lastSend, lastSpeedTime;
    private double lastSpeedX, lastSpeedZ;
    private Object attackKey, useKey;
    private Object[] slotEnums;
    private final Map<String, String> sent = new HashMap<String, String>();
    volatile boolean publish;
    /** A client mod asked for the stats (CryoClient#stats). */
    volatile boolean wanted;

    private Stats() {}

    /** Click counting from KeyMapping.click (each press, also several in one frame). */
    void install() {
        Bridge.addHook("bridge", "net.minecraft.client.KeyMapping", "click", null, At.HEAD, new CryoHookCallback() {
            @Override public void call(CryoCallback ci) {
                Object key = ci.arg(0);
                if (key == null) return;
                if (attackKey == null) {
                    if (Bridge.minecraftClass == null) return;
                    readClickKeys();
                }
                long now = System.currentTimeMillis();
                if (key.equals(attackKey)) {
                    addClick(leftClicks, true, now);
                    lastHookClick = now;
                } else if (key.equals(useKey)) {
                    addClick(rightClicks, false, now);
                    lastHookClick = now;
                }
            }
        });
    }

    private synchronized void addClick(long[] ring, boolean left, long now) {
        if (left) {
            ring[leftHead] = now;
            leftHead = (leftHead + 1) % ring.length;
        } else {
            ring[rightHead] = now;
            rightHead = (rightHead + 1) % ring.length;
        }
    }

    private synchronized int count(long[] ring) {
        long since = System.currentTimeMillis() - 1000L;
        int n = 0;
        for (long t : ring) if (t > since) n++;
        return n;
    }

    private void readClickKeys() {
        try {
            Ref o = mc().get("options");
            attackKey = o.get("keyAttack").get("key").raw();
            useKey = o.get("keyUse").get("key").raw();
        } catch (Throwable t) {
            attackKey = new Object();
            useKey = new Object();
        }
    }

    private static Ref mc() {
        return RefImpl.ofType(Bridge.minecraftClass).call("getInstance");
    }

    private boolean ok(String piece) {
        return !broken.contains(piece);
    }

    private void fail(String piece, Throwable t) {
        if (broken.add(piece)) Bridge.log("Game info '" + piece + "' not available on this version: " + t);
    }

    // ------------------------------------------------------------------ reading (game thread)

    /** End of a frame. */
    void onFrame() {
        if (Bridge.minecraftClass == null || !(publish || wanted)) return;
        long now = System.currentTimeMillis();
        Ref minecraft;
        try {
            minecraft = mc();
        } catch (Throwable t) {
            return;
        }
        Ref player = RefImpl.EMPTY;
        try { player = minecraft.get("player"); } catch (Throwable ignored) {}
        boolean world = player.exists();
        inWorld = world;
        if (ok("fps")) {
            try {
                fps = minecraft.has("getFps") ? minecraft.call("getFps").asInt(0) : minecraft.get("fps").asInt(0);
            } catch (Throwable t) { fail("fps", t); }
        }
        if (ok("keys")) {
            try {
                Ref o = minecraft.get("options");
                int k = 0;
                for (int i = 0; i < KEY_FIELDS.length; i++) {
                    if (o.get(KEY_FIELDS[i]).call("isDown").asBoolean(false)) k |= 1 << i;
                }
                keys = k;
                //sem o gancho de clique (versão sem KeyMapping.click): conta pelas bordas de subida
                boolean attack = (k & (1 << 7)) != 0, use = (k & (1 << 8)) != 0;
                if (now - lastHookClick > 3000L) {
                    if (attack && !lastAttackDown) addClick(leftClicks, true, now);
                    if (use && !lastUseDown) addClick(rightClicks, false, now);
                }
                lastAttackDown = attack;
                lastUseDown = use;
            } catch (Throwable t) { fail("keys", t); }
        }
        if (world) {
            if (ok("position")) {
                try {
                    x = player.call("getX").asDouble(0);
                    y = player.call("getY").asDouble(0);
                    z = player.call("getZ").asDouble(0);
                    float yw = player.call("getYRot").asFloat(0f);
                    yw = yw % 360f;
                    if (yw >= 180f) yw -= 360f;
                    if (yw < -180f) yw += 360f;
                    yaw = yw;
                    pitch = player.call("getXRot").asFloat(0f);
                } catch (Throwable t) { fail("position", t); }
            }
            if (now - lastSpeedTime >= 250L) {
                double dt = (now - lastSpeedTime) / 1000.0;
                if (lastSpeedTime > 0 && dt < 2.0) {
                    double dx = x - lastSpeedX, dz = z - lastSpeedZ;
                    double v = Math.sqrt(dx * dx + dz * dz) / dt;
                    speed = v > 200 ? 0 : v;
                }
                lastSpeedX = x;
                lastSpeedZ = z;
                lastSpeedTime = now;
            }
            if (now - lastSlow >= 250L) {
                lastSlow = now;
                readSlow(minecraft, player);
            }
        } else {
            speed = 0;
            lastSpeedTime = 0;
        }
        if (publish && now - lastSend >= 33L) {
            lastSend = now;
            send();
        }
    }

    private void readSlow(Ref minecraft, Ref player) {
        //teclas de atacar/usar podem ser trocadas nas opções
        readClickKeys();
        if (ok("health")) {
            try {
                health = player.call("getHealth").asFloat(0f);
                maxHealth = player.call("getMaxHealth").asFloat(20f);
                armorPoints = player.call("getArmorValue").asInt(0);
            } catch (Throwable t) { fail("health", t); }
        }
        if (ok("food")) {
            try { food = player.call("getFoodData").call("getFoodLevel").asInt(0); } catch (Throwable t) { fail("food", t); }
        }
        if (ok("xp")) {
            try { xpLevel = player.get("experienceLevel").asInt(0); } catch (Throwable t) { fail("xp", t); }
        }
        if (ok("items")) {
            try {
                if (slotEnums == null) {
                    Ref slot = Ref.type("net.minecraft.world.entity.EquipmentSlot");
                    slotEnums = new Object[]{slot.get("HEAD").raw(), slot.get("CHEST").raw(), slot.get("LEGS").raw(), slot.get("FEET").raw(),
                        slot.get("MAINHAND").raw(), slot.get("OFFHAND").raw()};
                }
                List<CryoItem> a = new ArrayList<CryoItem>(4);
                for (int i = 0; i < 4; i++) a.add(item(player.call("getItemBySlot", slotEnums[i])));
                armor = Collections.unmodifiableList(a);
                mainHand = item(player.call("getItemBySlot", slotEnums[4]));
                offHand = item(player.call("getItemBySlot", slotEnums[5]));
            } catch (Throwable t) { fail("items", t); }
        }
        if (ok("effects")) {
            try {
                List<CryoEffect> list = new ArrayList<CryoEffect>();
                for (Ref e : player.call("getActiveEffects").list()) {
                    Ref eff = e.call("getEffect");
                    String id = holderId(eff, "MOB_EFFECT");
                    boolean infinite = e.has("isInfiniteDuration") && e.call("isInfiniteDuration").asBoolean(false);
                    list.add(new CryoEffect(id, e.call("getAmplifier").asInt(0), infinite ? -1 : e.call("getDuration").asInt(0)));
                    if (list.size() >= 24) break;
                }
                effects = Collections.unmodifiableList(list);
            } catch (Throwable t) { fail("effects", t); }
        }
        Ref level = RefImpl.EMPTY;
        try { level = minecraft.get("level"); } catch (Throwable ignored) {}
        if (level.exists()) {
            if (ok("time")) {
                try { dayTime = level.call("getDayTime").asLong(0); } catch (Throwable t) { fail("time", t); }
            }
            if (ok("dimension")) {
                try { dimension = keyPath(level.call("dimension").asString()); } catch (Throwable t) { fail("dimension", t); }
            }
            if (ok("biome")) {
                try {
                    Ref pos = player.call("blockPosition");
                    Ref b = level.call("getBiome", pos.raw());
                    biome = b.is("net.minecraft.core.Holder") ? holderId(b, null) : "";
                } catch (Throwable t) { fail("biome", t); }
            }
        }
        if (ok("server")) {
            try {
                Ref data = minecraft.call("getCurrentServer");
                server = data.exists() ? data.get("ip").asString() : "singleplayer";
            } catch (Throwable t) { fail("server", t); }
        }
        if (ok("ping")) {
            try {
                Ref conn = minecraft.call("getConnection");
                Ref info = conn.exists() ? conn.call("getPlayerInfo", player.call("getUUID").raw()) : RefImpl.EMPTY;
                ping = info.exists() ? info.call("getLatency").asInt(0) : 0;
            } catch (Throwable t) { fail("ping", t); }
        }
    }

    private static final Map<String, String> itemIds = Collections.synchronizedMap(new LinkedHashMap<String, String>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, String> e) { return size() > 512; }
    });

    private CryoItem item(Ref stack) {
        if (!stack.exists() || stack.call("isEmpty").asBoolean(true)) return CryoItem.EMPTY;
        Ref item = stack.call("getItem");
        int max = stack.call("isDamageableItem").asBoolean(false) ? stack.call("getMaxDamage").asInt(0) : 0;
        int dmg = max > 0 ? stack.call("getDamageValue").asInt(0) : 0;
        return new CryoItem(itemId(item), stack.call("getCount").asInt(1), dmg, max);
    }

    private String itemId(Ref item) {
        Object raw = item.raw();
        String cacheKey = raw.getClass().getName() + "@" + System.identityHashCode(raw);
        String id = itemIds.get(cacheKey);
        if (id != null) return id;
        id = registryId(item, "ITEM");
        itemIds.put(cacheKey, id);
        return id;
    }

    /** Registry id of a game object: BuiltInRegistries (1.19.3+) or Registry (older). */
    String registryId(Ref obj, String registry) {
        String[] owners = {"net.minecraft.core.registries.BuiltInRegistries", "net.minecraft.core.Registry"};
        for (String owner : owners) {
            if (broken.contains("reg:" + owner)) continue;
            try {
                Ref reg = Ref.type(owner);
                if (!reg.exists() || !reg.has(registry)) continue;
                String s = reg.get(registry).call("getKey", obj.raw()).asString();
                if (s != null && !"null".equals(s)) return s;
            } catch (Throwable t) {
                broken.add("reg:" + owner);
            }
        }
        String s = obj.asString();
        return s == null ? "" : (s.indexOf(':') < 0 ? "minecraft:" + s : s);
    }

    /** Holder (1.18.2+), or the object itself (older): its registry id. */
    private String holderId(Ref obj, String registry) {
        if (obj.is("net.minecraft.core.Holder")) {
            try {
                if (obj.has("getRegisteredName")) {
                    String s = obj.call("getRegisteredName").asString();
                    if (s != null && s.indexOf(':') > 0) return s;
                }
            } catch (Throwable ignored) {}
            try {
                Ref key = obj.call("unwrapKey");
                Object opt = key.raw();
                if (opt instanceof java.util.Optional && ((java.util.Optional<?>) opt).isPresent()) {
                    return keyPath(String.valueOf(((java.util.Optional<?>) opt).get()));
                }
            } catch (Throwable ignored) {}
            try {
                return registry == null ? "" : registryId(obj.call("value"), registry);
            } catch (Throwable ignored) {}
            return "";
        }
        return registry == null ? "" : registryId(obj, registry);
    }

    /** "ResourceKey[minecraft:dimension / minecraft:overworld]" -> "minecraft:overworld". */
    static String keyPath(String s) {
        if (s == null) return "";
        int slash = s.lastIndexOf(" / ");
        if (slash >= 0) s = s.substring(slash + 3);
        if (s.endsWith("]")) s = s.substring(0, s.length() - 1);
        return s.trim();
    }

    // ------------------------------------------------------------------ stream to the Launcher

    private void send() {
        Link l = Bridge.link;
        if (l == null || !l.linked) return;
        Map<String, String> now = new LinkedHashMap<String, String>();
        now.put("w", inWorld ? "1" : "0");
        now.put("fps", String.valueOf(fps));
        now.put("k", String.valueOf(keys));
        now.put("cps", String.valueOf(getCps()));
        now.put("rcps", String.valueOf(getRightCps()));
        if (inWorld) {
            now.put("x", fmt(x));
            now.put("y", fmt(y));
            now.put("z", fmt(z));
            now.put("yaw", fmt(yaw));
            now.put("pitch", fmt(pitch));
            now.put("spd", fmt(speed));
            now.put("hp", fmt(health));
            now.put("mhp", fmt(maxHealth));
            now.put("food", String.valueOf(food));
            now.put("arm", String.valueOf(armorPoints));
            now.put("lvl", String.valueOf(xpLevel));
            List<CryoItem> a = armor;
            for (int i = 0; i < 4 && i < a.size(); i++) now.put("a" + i, enc(a.get(i)));
            now.put("mh", enc(mainHand));
            now.put("oh", enc(offHand));
            StringBuilder fx = new StringBuilder();
            for (CryoEffect e : effects) {
                if (fx.length() > 0) fx.append(',');
                fx.append(e.id).append(':').append(e.amplifier).append(':').append(e.duration);
            }
            now.put("fx", fx.toString());
            now.put("bio", biome);
            now.put("dim", dimension);
            now.put("dt", String.valueOf(dayTime));
            now.put("ping", String.valueOf(ping));
            now.put("srv", server == null ? "" : server);
        }
        List<String> fields = new ArrayList<String>();
        fields.add("S");
        for (Map.Entry<String, String> e : now.entrySet()) {
            if (e.getValue().equals(sent.get(e.getKey()))) continue;
            sent.put(e.getKey(), e.getValue());
            fields.add(e.getKey() + "=" + e.getValue());
        }
        if (fields.size() > 1) l.sendStats(Link.line(fields.toArray(new String[0])));
    }

    /** The link reconnected: send everything again. */
    void resend() {
        sent.clear();
    }

    private static String enc(CryoItem i) {
        return i.isEmpty() ? "" : i.id + "|" + i.count + "|" + i.damage + "|" + i.maxDamage;
    }

    private static String fmt(double v) {
        long r = Math.round(v * 100.0);
        return String.valueOf(r / 100.0);
    }

    // ------------------------------------------------------------------ CryoGameStats

    @Override public boolean inWorld() { return inWorld; }
    @Override public double getX() { return x; }
    @Override public double getY() { return y; }
    @Override public double getZ() { return z; }
    @Override public float getYaw() { return yaw; }
    @Override public float getPitch() { return pitch; }

    @Override public String getFacing() {
        float yw = yaw;
        int i = Math.round(yw / 90f) & 3;
        //Minecraft: yaw 0 = sul, 90 = oeste, 180 = norte, -90 = leste
        return new String[]{"south", "west", "north", "east"}[i];
    }

    @Override public int getFps() { return fps; }
    @Override public int getCps() { return count(leftClicks); }
    @Override public int getRightCps() { return count(rightClicks); }

    @Override public boolean isKeyDown(String key) {
        int i = Arrays.asList(KEY_NAMES).indexOf(key);
        return i >= 0 && (keys & (1 << i)) != 0;
    }

    @Override public double getSpeed() { return speed; }
    @Override public float getHealth() { return health; }
    @Override public float getMaxHealth() { return maxHealth; }
    @Override public int getFood() { return food; }
    @Override public int getArmorPoints() { return armorPoints; }
    @Override public int getXpLevel() { return xpLevel; }
    @Override public List<CryoItem> getArmor() { return armor; }
    @Override public CryoItem getMainHand() { return mainHand; }
    @Override public CryoItem getOffHand() { return offHand; }
    @Override public List<CryoEffect> getEffects() { return effects; }
    @Override public String getBiome() { return biome; }
    @Override public String getDimension() { return dimension; }
    @Override public long getDay() { return dayTime / 24000L; }

    @Override public String getTimeOfDay() {
        long t = (dayTime + 6000L) % 24000L;
        int h = (int) (t / 1000L);
        int m = (int) ((t % 1000L) * 60L / 1000L);
        return (h < 10 ? "0" : "") + h + ":" + (m < 10 ? "0" : "") + m;
    }

    @Override public int getPing() { return ping; }
    @Override public String getServer() { return server; }
}
