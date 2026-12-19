package com.russoviller.cryogenic.client.bridge;

import com.russoviller.cryogenic.client.api.CryoRefException;
import com.russoviller.cryogenic.client.api.Ref;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** {@link Ref} implementation: reflection with Mojang names translated by {@link Mappings}. */
final class RefImpl extends Ref {
    static final RefImpl EMPTY = new RefImpl(null, null);

    private final Object obj;
    /** Static type (type Refs) or null. */
    private final Class<?> type;

    private RefImpl(Object obj, Class<?> type) {
        this.obj = obj;
        this.type = type;
    }

    static Ref wrap(Object o) {
        if (o instanceof Ref) return (Ref) o;
        return o == null ? EMPTY : new RefImpl(o, null);
    }

    static Ref ofType(Class<?> c) {
        return c == null ? EMPTY : new RefImpl(null, c);
    }

    private Class<?> target() {
        return obj != null ? obj.getClass() : type;
    }

    private static Object unwrap(Object o) {
        return o instanceof Ref ? ((Ref) o).raw() : o;
    }

    private static Object[] unwrapAll(Object[] args) {
        if (args == null) return new Object[0];
        Object[] out = new Object[args.length];
        for (int i = 0; i < args.length; i++) out[i] = unwrap(args[i]);
        return out;
    }

    @Override public Object raw() { return obj != null ? obj : type; }

    @Override public boolean exists() { return obj != null || type != null; }

    @Override public String typeName() {
        Class<?> c = target();
        return c == null ? "null" : Members.namedOf(c);
    }

    @Override public Class<?> runtimeClass() { return target(); }

    @Override public boolean is(String mojangClassName) {
        if (obj == null) return false;
        Class<?> c = RuntimeImpl.INSTANCE.findClass(mojangClassName);
        return c != null && c.isInstance(obj);
    }

    @Override public boolean has(String member) {
        Class<?> c = target();
        if (c == null) return false;
        return Members.field(c, member) != null || Members.methods(c, member).length > 0;
    }

    @Override public Ref get(String name) {
        Class<?> c = target();
        if (c == null) return EMPTY;
        Field f = Members.field(c, name);
        if (f == null) throw new CryoRefException("No field '" + name + "' in " + typeName());
        try {
            boolean isStatic = Modifier.isStatic(f.getModifiers());
            return wrap(f.get(isStatic ? null : obj));
        } catch (IllegalAccessException e) {
            throw new CryoRefException("Field '" + name + "' of " + typeName() + " is not accessible", e);
        }
    }

    @Override public Ref set(String name, Object value) {
        Class<?> c = target();
        if (c == null) return this;
        Field f = Members.field(c, name);
        if (f == null) throw new CryoRefException("No field '" + name + "' in " + typeName());
        try {
            boolean isStatic = Modifier.isStatic(f.getModifiers());
            f.set(isStatic ? null : obj, Members.convert(f.getType(), unwrap(value)));
        } catch (IllegalAccessException e) {
            throw new CryoRefException("Field '" + name + "' of " + typeName() + " cannot be changed", e);
        }
        return this;
    }

    @Override public Ref call(String name, Object... args) {
        Class<?> c = target();
        if (c == null) return EMPTY;
        Object[] a = unwrapAll(args);
        Method[] all = Members.methods(c, name);
        if (all.length == 0) throw new CryoRefException("No method '" + name + "' in " + typeName());
        Method m = Members.pick(all, a);
        if (m == null) throw new CryoRefException("No method '" + name + "' in " + typeName() + " accepts " + describe(a));
        return invoke(m, a);
    }

    @Override public Ref callExact(String name, String descriptor, Object... args) {
        Class<?> c = target();
        if (c == null) return EMPTY;
        Object[] a = unwrapAll(args);
        String runtimeDesc = Bridge.mappings().descToRuntime(descriptor);
        String params = runtimeDesc.substring(0, runtimeDesc.indexOf(')') + 1);
        for (Method m : Members.methods(c, name)) {
            if (paramDesc(m).equals(params)) return invoke(m, a);
        }
        throw new CryoRefException("No method '" + name + descriptor + "' in " + typeName());
    }

    private static String paramDesc(Method m) {
        StringBuilder sb = new StringBuilder("(");
        for (Class<?> p : m.getParameterTypes()) sb.append(desc(p));
        return sb.append(')').toString();
    }

    private static String desc(Class<?> c) {
        if (c.isArray()) return "[" + desc(c.getComponentType());
        if (c == int.class) return "I";
        if (c == long.class) return "J";
        if (c == float.class) return "F";
        if (c == double.class) return "D";
        if (c == boolean.class) return "Z";
        if (c == byte.class) return "B";
        if (c == char.class) return "C";
        if (c == short.class) return "S";
        if (c == void.class) return "V";
        return "L" + c.getName().replace('.', '/') + ";";
    }

    private Ref invoke(Method m, Object[] a) {
        boolean isStatic = Modifier.isStatic(m.getModifiers());
        if (!isStatic && obj == null) throw new CryoRefException("Method '" + m.getName() + "' needs an object, not a type");
        try {
            return wrap(m.invoke(isStatic ? null : obj, Members.convert(m.getParameterTypes(), a)));
        } catch (IllegalAccessException e) {
            Method pub = Members.publicVersion(m);
            if (pub != m) {
                try {
                    return wrap(pub.invoke(isStatic ? null : obj, Members.convert(pub.getParameterTypes(), a)));
                } catch (Throwable ignored) {}
            }
            throw new CryoRefException("Method '" + m.getName() + "' is not accessible", e);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            if (cause instanceof RuntimeException) throw (RuntimeException) cause;
            throw new CryoRefException("Method '" + m.getName() + "' failed: " + cause, cause);
        }
    }

    @Override public Ref create(Object... args) {
        Class<?> c = target();
        if (c == null) return EMPTY;
        Object[] a = unwrapAll(args);
        Constructor<?>[] all = Members.constructors(c);
        Constructor<?> k = Members.pick(all, a);
        if (k == null) throw new CryoRefException("No constructor of " + typeName() + " accepts " + describe(a));
        Members.access(k);
        try {
            return wrap(k.newInstance(Members.convert(k.getParameterTypes(), a)));
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            throw new CryoRefException("Creating " + typeName() + " failed: " + cause, cause);
        } catch (Exception e) {
            throw new CryoRefException("Creating " + typeName() + " failed: " + e, e);
        }
    }

    @Override public List<Ref> list() {
        if (obj == null) return Collections.emptyList();
        List<Ref> out = new ArrayList<Ref>();
        if (obj instanceof Iterable) {
            for (Object o : (Iterable<?>) obj) out.add(wrap(o));
        } else if (obj instanceof Map) {
            for (Object o : ((Map<?, ?>) obj).values()) out.add(wrap(o));
        } else if (obj.getClass().isArray()) {
            int n = Array.getLength(obj);
            for (int i = 0; i < n; i++) out.add(wrap(Array.get(obj, i)));
        }
        return out;
    }

    @Override public int asInt(int def) {
        if (obj instanceof Number) return ((Number) obj).intValue();
        if (obj instanceof Boolean) return ((Boolean) obj) ? 1 : 0;
        return def;
    }

    @Override public long asLong(long def) {
        return obj instanceof Number ? ((Number) obj).longValue() : def;
    }

    @Override public float asFloat(float def) {
        return obj instanceof Number ? ((Number) obj).floatValue() : def;
    }

    @Override public double asDouble(double def) {
        return obj instanceof Number ? ((Number) obj).doubleValue() : def;
    }

    @Override public boolean asBoolean(boolean def) {
        if (obj instanceof Boolean) return (Boolean) obj;
        if (obj instanceof Number) return ((Number) obj).intValue() != 0;
        return def;
    }

    @Override public String asString() {
        if (obj == null) return null;
        if (obj instanceof String) return (String) obj;
        //texto do jogo (Component): o texto simples
        if (is("net.minecraft.network.chat.Component")) {
            try {
                return call("getString").asString();
            } catch (Throwable ignored) {}
        }
        return String.valueOf(obj);
    }

    @Override public <T> T as(Class<T> t) {
        return t.isInstance(obj) ? t.cast(obj) : null;
    }

    private static String describe(Object[] a) {
        StringBuilder sb = new StringBuilder("(");
        for (int i = 0; i < a.length; i++) {
            if (i > 0) sb.append(", ");
            sb.append(a[i] == null ? "null" : a[i].getClass().getSimpleName());
        }
        return sb.append(')').toString();
    }
}
