package com.russoviller.cryogenic.client.bridge;

import com.russoviller.cryogenic.client.api.At;
import com.russoviller.cryogenic.client.api.CryoCallback;
import com.russoviller.cryogenic.client.api.CryoClientMod;
import com.russoviller.cryogenic.client.api.CryoClientRuntime;
import com.russoviller.cryogenic.client.api.CryoHookCallback;
import com.russoviller.cryogenic.client.api.Ref;

import java.io.File;
import java.lang.instrument.Instrumentation;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Core of the Cryogenic client bridge (inside the game JVM): config, names (mappings), hooks,
 * the client mods and the built-in events (tick, frame, camera, world).
 */
final class Bridge {
    private Bridge() {}

    static final String MINECRAFT = "net/minecraft/client/Minecraft";

    static Config config;
    static Instrumentation inst;
    static volatile Mappings mappings;
    private static volatile Mappings.Ns ns = Mappings.Ns.NAMED;
    private static final CountDownLatch mappingsReady = new CountDownLatch(1);
    private static volatile String mappingsError;

    static volatile ClassLoader gameLoader;
    static volatile Class<?> minecraftClass;
    private static volatile boolean nsConfirmed;

    static final List<ClientImpl> clients = new CopyOnWriteArrayList<ClientImpl>();
    private static final List<HookSpec> specs = new CopyOnWriteArrayList<HookSpec>();
    /** runtime class -> targets (recalculado quando entra hook novo). */
    private static final Map<String, List<Target>> targetCache = new ConcurrentHashMap<String, List<Target>>();
    private static final Map<String, Boolean> loadedClasses = new ConcurrentHashMap<String, Boolean>();

    static final ConcurrentLinkedQueue<Runnable> gameQueue = new ConcurrentLinkedQueue<Runnable>();
    static volatile Thread gameThread;
    static volatile boolean gameReady;
    static final CameraImpl camera = new CameraImpl();
    static Link link;

    static final class Target {
        final HookSpec spec;
        final String runtimeName;
        final String runtimeDesc;

        Target(HookSpec spec, String runtimeName, String runtimeDesc) {
            this.spec = spec;
            this.runtimeName = runtimeName;
            this.runtimeDesc = runtimeDesc;
        }
    }

    // ------------------------------------------------------------------ start

    static void start(String args, Instrumentation instrumentation) throws Exception {
        inst = instrumentation;
        config = Config.read(args);
        ns = config.namespaceHint();
        log("Cryogenic client bridge " + Config.VERSION + " - Minecraft " + config.mc + " (" + config.loader + "), names: " + ns.name().toLowerCase());
        CryoClientRuntime.Holder.INSTANCE = new RuntimeImpl();
        Dispatcher.install();
        loadMappingsAsync(ns);
        inst.addTransformer(new HookTransformer(), true);
        if (config.port > 0) {
            link = new Link(config.port, config.token);
            link.start();
        }
        installBuiltins();
        Stats.INSTANCE.publish = config.stats;
        for (Config.ModEntry m : config.mods) loadMod(m);
        Runtime.getRuntime().addShutdownHook(new Thread(new Runnable() {
            @Override public void run() {
                for (ClientImpl c : clients) {
                    try { c.mod.onGameExit(); } catch (Throwable ignored) {}
                }
            }
        }, "CryoBridge-exit"));
    }

    private static void loadMappingsAsync(final Mappings.Ns which) {
        if (which == Mappings.Ns.NAMED) {
            mappings = Mappings.named();
            mappingsReady.countDown();
            return;
        }
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                long t0 = System.nanoTime();
                try {
                    List<String> second = null;
                    if (which == Mappings.Ns.INTERMEDIARY) second = Mappings.readTiny(config.findIntermediary());
                    else if (which == Mappings.Ns.SRG) second = Mappings.readTsrg(config.srgFile());
                    mappings = Mappings.load(which, config.mojangFile(), second);
                    log("Names ready: " + which.name().toLowerCase() + ", " + mappings.classCount() + " classes in "
                        + (System.nanoTime() - t0) / 1000000 + " ms");
                } catch (Throwable e) {
                    mappingsError = String.valueOf(e);
                    log("Could not load the game names (" + which.name().toLowerCase() + "): " + e + " - using Mojang names as they are");
                    mappings = Mappings.named();
                } finally {
                    mappingsReady.countDown();
                }
            }
        }, "CryoBridge-mappings");
        t.setDaemon(true);
        t.start();
    }

    static Mappings mappings() {
        Mappings m = mappings;
        if (m != null) return m;
        try {
            if (!mappingsReady.await(60, TimeUnit.SECONDS)) log("Waiting for the game names timed out");
        } catch (InterruptedException ignored) {}
        m = mappings;
        return m != null ? m : Mappings.named();
    }

    // ------------------------------------------------------------------ class loading

    /** Called for every class: finds the game class loader and confirms the names in use. */
    static void onClassSeen(String className, ClassLoader loader, byte[] bytes) {
        if (!nsConfirmed) {
            if (className.equals(MINECRAFT)) {
                //nomes Mojang na classe principal: 26.1+/NeoForge/Forge novo (named) ou Forge antigo (srg)
                Mappings.Ns real = hasSrgMembers(bytes) ? Mappings.Ns.SRG : Mappings.Ns.NAMED;
                confirm(real, loader);
            } else if (className.equals("net/minecraft/class_310")) {
                confirm(Mappings.Ns.INTERMEDIARY, loader);
            } else if (ns == Mappings.Ns.OFFICIAL) {
                Mappings m = mappings;
                if (m != null && !m.isIdentity() && className.equals(m.classToRuntime(MINECRAFT))) confirm(Mappings.Ns.OFFICIAL, loader);
            }
        }
    }

    private static void confirm(Mappings.Ns real, ClassLoader loader) {
        nsConfirmed = true;
        gameLoader = loader;
        if (real != ns) {
            log("The game uses " + real.name().toLowerCase() + " names (expected " + ns.name().toLowerCase() + ")");
            ns = real;
            if (real == Mappings.Ns.NAMED) {
                mappings = Mappings.named();
                targetCache.clear();
            } else if (real == Mappings.Ns.SRG && config.srgFile() != null) {
                //recarrega já (a classe principal está carregando agora)
                try {
                    mappings = Mappings.load(real, config.mojangFile(), Mappings.readTsrg(config.srgFile()));
                } catch (Throwable e) {
                    log("SRG names failed: " + e);
                    mappings = Mappings.named();
                }
                targetCache.clear();
            }
        }
    }

    private static boolean hasSrgMembers(byte[] bytes) {
        //nomes SRG de métodos/campos aparecem no pool de constantes como m_123_ / f_123_ / func_123_ / field_123_
        String s = new String(bytes, java.nio.charset.StandardCharsets.ISO_8859_1);
        return SRG_NAME.matcher(s).find();
    }

    private static final java.util.regex.Pattern SRG_NAME = java.util.regex.Pattern.compile("\\b(?:m_|f_|func_|field_)\\d{2,}_");

    static String namespace() {
        return ns.name().toLowerCase();
    }

    /** Hooks for a class being loaded (runtime internal name). */
    static List<Target> targetsFor(String runtimeClass) {
        loadedClasses.put(runtimeClass, Boolean.TRUE);
        if (specs.isEmpty()) return null;
        List<Target> cached = targetCache.get(runtimeClass);
        if (cached != null) return cached;
        Mappings m = mappings();
        List<Target> out = new ArrayList<Target>(2);
        for (HookSpec s : specs) {
            if (!m.classToRuntime(s.namedClass).equals(runtimeClass)) continue;
            for (Mappings.MethodEntry e : m.methodsToRuntime(s.namedClass, s.method, s.namedDesc)) {
                out.add(new Target(s, e.runtimeName, s.namedDesc == null && m.isIdentity() ? null : e.runtimeDesc));
            }
        }
        List<Target> result = out.isEmpty() ? Collections.<Target>emptyList() : out;
        targetCache.put(runtimeClass, result);
        return result;
    }

    static HookSpec addHook(String owner, String mojangClass, String method, String desc, At at, CryoHookCallback cb) {
        String named = mojangClass.replace('.', '/');
        HookSpec spec = new HookSpec(owner, named, method, desc, at, cb);
        Dispatcher.register(spec);
        specs.add(spec);
        String runtime = mappings == null ? null : mappings.classToRuntime(named);
        targetCache.clear();
        //classe já carregada: transforma de novo
        if (runtime != null && loadedClasses.containsKey(runtime) && inst != null) {
            Class<?> c = findLoaded(runtime);
            if (c != null) {
                try {
                    inst.retransformClasses(c);
                } catch (Throwable e) {
                    logFor(owner, "Could not re-transform " + mojangClass + ": " + e);
                }
            }
        }
        return spec;
    }

    private static Class<?> findLoaded(String runtimeInternal) {
        String dotted = runtimeInternal.replace('/', '.');
        for (Class<?> c : inst.getAllLoadedClasses()) if (c.getName().equals(dotted)) return c;
        return null;
    }

    // ------------------------------------------------------------------ mods

    private static void loadMod(Config.ModEntry entry) {
        ClientImpl client = null;
        try {
            //jars do lado cliente do mod (separados por File.pathSeparator)
            List<URL> urls = new ArrayList<URL>();
            for (String part : entry.jar.split(java.util.regex.Pattern.quote(File.pathSeparator))) {
                if (!part.isEmpty()) urls.add(new File(part).toURI().toURL());
            }
            URLClassLoader cl = new URLClassLoader(urls.toArray(new URL[0]), Bridge.class.getClassLoader());
            Object o = cl.loadClass(entry.main).getDeclaredConstructor().newInstance();
            if (!(o instanceof CryoClientMod)) throw new IllegalStateException(entry.main + " does not implement CryoClientMod");
            client = new ClientImpl(entry, (CryoClientMod) o);
            clients.add(client);
            client.mod.onLoad(client);
            client.log("Client side loaded");
        } catch (Throwable t) {
            Throwable c = t.getCause() != null && t instanceof java.lang.reflect.InvocationTargetException ? t.getCause() : t;
            logFor(entry.id, "Client side failed to load: " + c);
            if (client != null) clients.remove(client);
        }
    }

    private static volatile ClientImpl system;

    /** Cliente interno (ações das skins do menu, sem mod Java). */
    static ClientImpl systemClient() {
        ClientImpl c = system;
        if (c == null) {
            Config.ModEntry e = new Config.ModEntry();
            e.id = "bridge";
            e.jar = "";
            e.main = "";
            e.modDir = config.gameDir;
            e.dataDir = System.getProperty("java.io.tmpdir", ".");
            c = new ClientImpl(e, new CryoClientMod() {
                @Override public void onLoad(com.russoviller.cryogenic.client.api.CryoClient client) {}
            });
            system = c;
        }
        return c;
    }

    static ClientImpl client(String modId) {
        for (ClientImpl c : clients) if (c.entry.id.equals(modId)) return c;
        return null;
    }

    // ------------------------------------------------------------------ built-in events

    private static Object lastLevel;
    private static long ticks;

    private static void installBuiltins() {
        //fim do tick do cliente: fila do jogo, eventos de mundo e onTick dos mods
        addHook("bridge", "net.minecraft.client.Minecraft", "tick", "()V", At.RETURN, new CryoHookCallback() {
            @Override public void call(CryoCallback ci) {
                onClientTick(ci.self());
            }
        });
        //câmera de cada quadro (posição e rotação já interpoladas):
        //Camera.setup(...) até 1.21.x e Camera.update(DeltaTracker) nas 26.x
        CryoHookCallback cameraCapture = new CryoHookCallback() {
            @Override public void call(CryoCallback ci) {
                camera.capture(ci.self(), ci.args());
            }
        };
        addHook("bridge", "net.minecraft.client.Camera", "setup", null, At.RETURN, cameraCapture);
        addHook("bridge", "net.minecraft.client.Camera", "update", null, At.RETURN, cameraCapture);
        //FOV real do quadro (corrida, zoom, efeitos): GameRenderer.getFov até 1.21.x, Camera.getFov nas 26.x
        CryoHookCallback fovCapture = new CryoHookCallback() {
            @Override public void call(CryoCallback ci) {
                Object v = ci.getReturnValue();
                if (v instanceof Number && ((Number) v).floatValue() > 1f) camera.fov = ((Number) v).floatValue();
            }
        };
        addHook("bridge", "net.minecraft.client.renderer.GameRenderer", "getFov", null, At.RETURN, fovCapture);
        addHook("bridge", "net.minecraft.client.Camera", "getFov", null, At.RETURN, fovCapture);
        //cliques (CPS) para as informações prontas do jogo
        Stats.INSTANCE.install();
        //ataque, dano, pulo, queda, passos (eventos do jogador)
        World.INSTANCE.install();
        //fim de cada quadro
        addHook("bridge", "net.minecraft.client.renderer.GameRenderer", "render", null, At.RETURN, new CryoHookCallback() {
            @Override public void call(CryoCallback ci) {
                onFrame();
            }
        });
    }

    private static void onClientTick(Object minecraft) {
        if (gameThread == null) gameThread = Thread.currentThread();
        if (minecraftClass == null && minecraft != null) {
            minecraftClass = minecraft.getClass();
            if (gameLoader == null) gameLoader = minecraftClass.getClassLoader();
        }
        Runnable r;
        int budget = 256;
        while (budget-- > 0 && (r = gameQueue.poll()) != null) {
            try { r.run(); } catch (Throwable t) { log("Game thread task failed: " + t); }
        }
        if (!gameReady) {
            gameReady = true;
            log("Game ready");
            if (link != null) link.sendState("ready", namespace());
            for (ClientImpl c : clients) c.gameReady();
        }
        ticks++;
        //mundo entrou/saiu (a cada tick, é só uma leitura de campo)
        Object level = null;
        try { level = Ref.of(minecraft).get("level").raw(); } catch (Throwable ignored) {}
        if (level != lastLevel) {
            if (lastLevel != null) for (ClientImpl c : clients) c.fireWorldLeave();
            if (level != null) for (ClientImpl c : clients) c.fireWorldJoin();
            lastLevel = level;
        }
        if (ticks % 20 == 0) camera.readWindow(minecraft);
        try {
            World.INSTANCE.onTick();
        } catch (Throwable t) {
            log("Player events failed: " + t);
        }
        for (ClientImpl c : clients) c.fireTick();
    }

    private static void onFrame() {
        if (!gameReady) return;
        try {
            Stats.INSTANCE.onFrame();
        } catch (Throwable t) {
            log("Game info failed: " + t);
        }
        camera.validFrame = lastLevel != null && camera.hasCapture;
        for (ClientImpl c : clients) c.fireFrame(camera);
    }

    static boolean onGameThread() {
        return Thread.currentThread() == gameThread;
    }

    // ------------------------------------------------------------------ log

    static void log(String msg) {
        System.out.println("[CryoBridge] " + msg);
    }

    static void logFor(String modId, String msg) {
        if ("bridge".equals(modId)) {
            log(msg);
            return;
        }
        System.out.println("[CryoMod/" + modId + "] " + msg);
        if (link != null) link.sendLog(modId, msg);
    }

    static Map<String, Object> debugInfo() {
        Map<String, Object> m = new HashMap<String, Object>();
        m.put("ns", namespace());
        m.put("mappingsError", mappingsError);
        return m;
    }
}
