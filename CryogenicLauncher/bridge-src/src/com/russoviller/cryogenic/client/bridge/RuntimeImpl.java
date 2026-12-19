package com.russoviller.cryogenic.client.bridge;

import com.russoviller.cryogenic.client.api.CryoClientRuntime;
import com.russoviller.cryogenic.client.api.Ref;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Class lookup (Mojang name -> runtime Class) and Ref factory. */
final class RuntimeImpl implements CryoClientRuntime {
    static RuntimeImpl INSTANCE;
    private static final Object NONE = new Object();
    private final Map<String, Object> classes = new ConcurrentHashMap<String, Object>();

    RuntimeImpl() {
        INSTANCE = this;
    }

    @Override public Ref ref(Object object) {
        return RefImpl.wrap(object);
    }

    @Override public Ref type(String mojangClassName) {
        Class<?> c = findClass(mojangClassName);
        if (c == null) throw new com.russoviller.cryogenic.client.api.CryoRefException("No class " + mojangClassName + " in this game");
        return RefImpl.ofType(c);
    }

    String runtimeName(String mojang) {
        return Bridge.mappings().classToRuntime(mojang.replace('.', '/')).replace('/', '.');
    }

    Class<?> findClass(String mojang) {
        Object hit = classes.get(mojang);
        if (hit != null) return hit == NONE ? null : (Class<?>) hit;
        String runtime = runtimeName(mojang);
        Class<?> c = load(runtime);
        if (c == null && !runtime.equals(mojang)) c = load(mojang);
        //só guarda "não existe" depois que o jogo já carregou (antes o class loader pode não existir)
        if (c != null) classes.put(mojang, c);
        else if (Bridge.gameReady) classes.put(mojang, NONE);
        return c;
    }

    private static Class<?> load(String name) {
        ClassLoader[] loaders = {
            Bridge.gameLoader,
            Bridge.minecraftClass != null ? Bridge.minecraftClass.getClassLoader() : null,
            Bridge.gameThread != null ? Bridge.gameThread.getContextClassLoader() : null,
            Thread.currentThread().getContextClassLoader(),
            ClassLoader.getSystemClassLoader()
        };
        for (ClassLoader l : loaders) {
            if (l == null) continue;
            try {
                return Class.forName(name, false, l);
            } catch (Throwable ignored) {}
        }
        return null;
    }
}
