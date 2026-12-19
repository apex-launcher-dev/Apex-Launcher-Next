package com.russoviller.cryogenic.client.bridge;

import com.russoviller.cryogenic.client.api.At;
import com.russoviller.cryogenic.client.api.CryoCamera;
import com.russoviller.cryogenic.client.api.CryoCanvas;
import com.russoviller.cryogenic.client.api.CryoGameStats;
import com.russoviller.cryogenic.client.api.CryoEntity;
import com.russoviller.cryogenic.client.api.CryoFetchCallback;
import com.russoviller.cryogenic.client.api.CryoPlayerListener;
import com.russoviller.cryogenic.client.api.CryoModuleListener;
import com.russoviller.cryogenic.client.api.CryoClient;
import com.russoviller.cryogenic.client.api.CryoClientMessageListener;
import com.russoviller.cryogenic.client.api.CryoClientMod;
import com.russoviller.cryogenic.client.api.CryoClientPrefs;
import com.russoviller.cryogenic.client.api.CryoFrameListener;
import com.russoviller.cryogenic.client.api.CryoHook;
import com.russoviller.cryogenic.client.api.CryoHookCallback;
import com.russoviller.cryogenic.client.api.Ref;

import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** {@link CryoClient} of one mod. */
final class ClientImpl implements CryoClient {
    static final int API_VERSION = 4;

    final Config.ModEntry entry;
    final CryoClientMod mod;
    private final PrefsImpl prefs;
    private final List<Runnable> ticks = new CopyOnWriteArrayList<Runnable>();
    private final List<CryoFrameListener> frames = new CopyOnWriteArrayList<CryoFrameListener>();
    private final List<Runnable> joins = new CopyOnWriteArrayList<Runnable>();
    private final List<Runnable> leaves = new CopyOnWriteArrayList<Runnable>();
    private final Map<String, List<CryoClientMessageListener>> listeners = new ConcurrentHashMap<String, List<CryoClientMessageListener>>();
    private final Map<String, CanvasImpl> canvases = new ConcurrentHashMap<String, CanvasImpl>();
    private int errors;

    ClientImpl(Config.ModEntry entry, CryoClientMod mod) {
        this.entry = entry;
        this.mod = mod;
        this.prefs = new PrefsImpl(new File(entry.dataDir, ".cryomod_prefs.properties"));
    }

    private void guard(String what, Throwable t) {
        int n = ++errors;
        if (n <= 20) log(what + " failed: " + t);
    }

    void gameReady() {
        try {
            mod.onGameReady(this);
        } catch (Throwable t) {
            guard("onGameReady", t);
        }
    }

    void fireTick() {
        for (Runnable r : ticks) {
            try { r.run(); } catch (Throwable t) { guard("onTick", t); }
        }
    }

    void fireFrame(CryoCamera cam) {
        for (CryoFrameListener l : frames) {
            try { l.onFrame(cam); } catch (Throwable t) { guard("onFrame", t); }
        }
    }

    void fireWorldJoin() {
        for (Runnable r : joins) {
            try { r.run(); } catch (Throwable t) { guard("onWorldJoin", t); }
        }
    }

    void fireWorldLeave() {
        for (Runnable r : leaves) {
            try { r.run(); } catch (Throwable t) { guard("onWorldLeave", t); }
        }
    }

    void deliver(String channel, String message) {
        List<CryoClientMessageListener> list = listeners.get(channel);
        if (list == null) list = listeners.get("*");
        if (list == null) return;
        for (CryoClientMessageListener l : list) {
            try { l.onMessage(channel, message); } catch (Throwable t) { guard("message listener", t); }
        }
    }

    @Override public int getApiVersion() { return API_VERSION; }
    @Override public String getModId() { return entry.id; }
    @Override public File getDataDirectory() { return new File(entry.dataDir); }
    @Override public File getModDirectory() { return new File(entry.modDir); }
    @Override public File getGameDirectory() { return new File(Bridge.config.gameDir); }
    @Override public String getMinecraftVersion() { return Bridge.config.mc; }
    @Override public String getLoader() { return Bridge.config.loader; }
    @Override public String getNamespace() { return Bridge.namespace(); }
    @Override public CryoClientPrefs getPreferences() { return prefs; }
    @Override public void log(String message) { Bridge.logFor(entry.id, message); }

    @Override public void send(String channel, String message) {
        if (Bridge.link != null) Bridge.link.sendMessage(entry.id, channel, message);
    }

    @Override public void addMessageListener(String channel, CryoClientMessageListener listener) {
        List<CryoClientMessageListener> list = listeners.get(channel);
        if (list == null) {
            list = new CopyOnWriteArrayList<CryoClientMessageListener>();
            listeners.put(channel, list);
        }
        list.add(listener);
    }

    @Override public void removeMessageListener(String channel, CryoClientMessageListener listener) {
        List<CryoClientMessageListener> list = listeners.get(channel);
        if (list != null) list.remove(listener);
    }

    @Override public boolean isLinked() { return Bridge.link != null && Bridge.link.linked; }

    @Override public boolean isGameReady() { return Bridge.gameReady; }

    @Override public Ref minecraft() {
        if (Bridge.minecraftClass == null) return RefImpl.EMPTY;
        try {
            return RefImpl.ofType(Bridge.minecraftClass).call("getInstance");
        } catch (Throwable t) {
            return RefImpl.EMPTY;
        }
    }

    @Override public Ref player() { return minecraft().exists() ? minecraft().get("player") : RefImpl.EMPTY; }
    @Override public Ref level() { return minecraft().exists() ? minecraft().get("level") : RefImpl.EMPTY; }
    @Override public Ref options() { return minecraft().exists() ? minecraft().get("options") : RefImpl.EMPTY; }
    @Override public Ref type(String mojangClassName) { return RuntimeImpl.INSTANCE.type(mojangClassName); }
    @Override public Ref wrap(Object object) { return RefImpl.wrap(object); }
    @Override public Class<?> findClass(String mojangClassName) { return RuntimeImpl.INSTANCE.findClass(mojangClassName); }
    @Override public String runtimeClassName(String mojangClassName) { return RuntimeImpl.INSTANCE.runtimeName(mojangClassName); }

    @Override public void runOnGameThread(Runnable action) {
        if (Bridge.onGameThread()) {
            try { action.run(); } catch (Throwable t) { guard("game thread task", t); }
        } else {
            Bridge.gameQueue.add(action);
        }
    }

    @Override public void onTick(Runnable listener) { ticks.add(listener); }
    @Override public void onFrame(CryoFrameListener listener) { frames.add(listener); }
    @Override public void onWorldJoin(Runnable listener) { joins.add(listener); }
    @Override public void onWorldLeave(Runnable listener) { leaves.add(listener); }

    @Override
    public CryoHook hook(String mojangClass, String method, String descriptor, At at, CryoHookCallback callback) {
        return Bridge.addHook(entry.id, mojangClass, method, descriptor, at, callback);
    }

    @Override public CryoCamera camera() { return Bridge.camera; }

    @Override public CryoCanvas canvas(String layer) {
        String key = layer == null ? "main" : layer;
        CanvasImpl c = canvases.get(key);
        if (c == null) {
            c = new CanvasImpl(entry.id, key);
            canvases.put(key, c);
        }
        return c;
    }

    // ------------------------------------------------------------------ game info

    @Override public CryoGameStats stats() {
        Stats.INSTANCE.wanted = true;
        return Stats.INSTANCE;
    }

    // ------------------------------------------------------------------ modules

    /** Estado vindo do Launcher pelo link (mais novo que o arquivo de configurações). */
    private final Map<String, String> moduleState = new ConcurrentHashMap<String, String>();
    private final List<CryoModuleListener> moduleListeners = new CopyOnWriteArrayList<CryoModuleListener>();

    private String moduleValue(String key) {
        String v = moduleState.get(key);
        return v != null ? v : prefs.getString(key, null);
    }

    @Override public boolean isModuleEnabled(String moduleId) {
        return "true".equals(moduleValue("module." + moduleId)) || "1".equals(moduleValue("module." + moduleId));
    }

    @Override public String getModuleSetting(String moduleId, String key, String def) {
        String v = moduleValue("module." + moduleId + "." + key);
        return v != null ? v : def;
    }

    @Override public float getModuleSetting(String moduleId, String key, float def) {
        String v = getModuleSetting(moduleId, key, (String) null);
        if (v == null) return def;
        try { return Float.parseFloat(v.trim()); } catch (NumberFormatException e) { return def; }
    }

    @Override public boolean getModuleSetting(String moduleId, String key, boolean def) {
        String v = getModuleSetting(moduleId, key, (String) null);
        return v == null ? def : "true".equalsIgnoreCase(v.trim()) || "1".equals(v.trim());
    }

    @Override public void addModuleListener(CryoModuleListener listener) { if (listener != null) moduleListeners.add(listener); }
    @Override public void removeModuleListener(CryoModuleListener listener) { moduleListeners.remove(listener); }

    void moduleChanged(final String moduleId, final boolean enabled) {
        moduleState.put("module." + moduleId, enabled ? "true" : "false");
        Bridge.gameQueue.add(new Runnable() {
            @Override public void run() {
                for (CryoModuleListener l : moduleListeners) {
                    try { l.onModuleChanged(moduleId, enabled); } catch (Throwable t) { guard("module listener", t); }
                }
            }
        });
    }

    void settingChanged(final String moduleId, final String key, final String value) {
        moduleState.put("module." + moduleId + "." + key, value);
        Bridge.gameQueue.add(new Runnable() {
            @Override public void run() {
                for (CryoModuleListener l : moduleListeners) {
                    try { l.onSettingChanged(moduleId, key, value); } catch (Throwable t) { guard("module listener", t); }
                }
            }
        });
    }

    // ------------------------------------------------------------------ chat

    @Override public boolean sendCommand(String command) {
        if (command == null) return false;
        final String cmd = command.startsWith("/") ? command.substring(1) : command;
        return onGame(new Chat() {
            @Override boolean run(Ref mc, Ref player) {
                Ref conn = player.get("connection");
                //1.19.3+: ClientPacketListener.sendCommand; 1.19-1.19.2: LocalPlayer.commandUnsigned/command; antes: chat("/...")
                if (conn.has("sendCommand")) { conn.call("sendCommand", cmd); return true; }
                if (conn.has("sendUnsignedCommand")) { conn.call("sendUnsignedCommand", cmd); return true; }
                if (player.has("commandUnsigned")) { player.call("commandUnsigned", cmd); return true; }
                if (player.has("command")) { player.call("command", cmd); return true; }
                if (player.has("chat")) { player.call("chat", "/" + cmd); return true; }
                return false;
            }
        });
    }

    @Override public boolean sendChat(final String message) {
        if (message == null || message.isEmpty()) return false;
        return onGame(new Chat() {
            @Override boolean run(Ref mc, Ref player) {
                Ref conn = player.get("connection");
                if (conn.has("sendChat")) { conn.call("sendChat", message); return true; }
                if (player.has("chat")) { player.call("chat", message); return true; }
                return false;
            }
        });
    }

    @Override public boolean showMessage(final String message) {
        if (message == null) return false;
        return onGame(new Chat() {
            @Override boolean run(Ref mc, Ref player) {
                Ref text;
                Ref component = type("net.minecraft.network.chat.Component");
                if (component.exists() && component.has("literal")) text = component.call("literal", message);
                else text = type("net.minecraft.network.chat.TextComponent").create(message);
                mc.get("gui").call("getChat").call("addMessage", text.raw());
                return true;
            }
        });
    }

    private abstract static class Chat {
        abstract boolean run(Ref mc, Ref player);
    }

    /** Runs on the game thread (now or at the next tick). False when there is no world. */
    private boolean onGame(final Chat action) {
        if (!player().exists()) return false;
        runOnGameThread(new Runnable() {
            @Override public void run() {
                try {
                    Ref mc = minecraft();
                    Ref p = mc.get("player");
                    if (!p.exists() || !action.run(mc, p)) log("Chat is not available on this version");
                } catch (Throwable t) {
                    guard("chat", t);
                }
            }
        });
        return true;
    }

    // ------------------------------------------------------------------ mundo e eventos

    @Override public CryoEntity self() { return World.INSTANCE.self(); }
    @Override public CryoEntity target() { return World.INSTANCE.target(); }
    @Override public java.util.List<CryoEntity> entities(double radius) { return World.INSTANCE.entities(Math.max(0, Math.min(radius, 256))); }

    @Override public void addPlayerListener(CryoPlayerListener listener) {
        if (listener != null) World.INSTANCE.listeners.add(new Object[]{this, listener});
    }

    @Override public void removePlayerListener(CryoPlayerListener listener) {
        for (Object[] l : World.INSTANCE.listeners) if (l[1] == listener) World.INSTANCE.listeners.remove(l);
    }

    @Override public void fetch(String url, CryoFetchCallback callback) {
        World.INSTANCE.request(this, url, "GET", null, null, callback);
    }

    @Override public void post(String url, String contentType, String body, CryoFetchCallback callback) {
        World.INSTANCE.request(this, url, "POST", contentType, body == null ? "" : body, callback);
    }
}
