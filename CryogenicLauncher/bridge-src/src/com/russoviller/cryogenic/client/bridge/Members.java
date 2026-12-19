package com.russoviller.cryogenic.client.bridge;

import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Finds fields/methods by Mojang name in the runtime classes (cached). */
final class Members {
    private Members() {}

    private static final Object NONE = new Object();
    private static final Map<Class<?>, Map<String, Object>> fieldCache = new ConcurrentHashMap<Class<?>, Map<String, Object>>();
    private static final Map<Class<?>, Map<String, Method[]>> methodCache = new ConcurrentHashMap<Class<?>, Map<String, Method[]>>();

    static String internal(Class<?> c) {
        return c.getName().replace('.', '/');
    }

    /** Mojang name of a runtime class (dotted), or the class name itself. */
    static String namedOf(Class<?> c) {
        if (c.isArray()) return namedOf(c.getComponentType()) + "[]";
        String n = Bridge.mappings().classToNamed(internal(c));
        return (n != null ? n : internal(c)).replace('/', '.');
    }

    static Field field(Class<?> start, String name) {
        Map<String, Object> per = fieldCache.get(start);
        if (per == null) {
            per = new ConcurrentHashMap<String, Object>();
            fieldCache.put(start, per);
        }
        Object hit = per.get(name);
        if (hit != null) return hit == NONE ? null : (Field) hit;
        Field f = findField(start, name);
        per.put(name, f == null ? NONE : f);
        return f;
    }

    private static Field findField(Class<?> start, String name) {
        Mappings m = Bridge.mappings();
        Deque<Class<?>> todo = new ArrayDeque<Class<?>>();
        Set<Class<?>> seen = new HashSet<Class<?>>();
        todo.add(start);
        while (!todo.isEmpty()) {
            Class<?> c = todo.poll();
            if (!seen.add(c)) continue;
            String named = m.classToNamed(internal(c));
            String runtime = named != null ? m.fieldToRuntime(named, name) : name;
            String desc = named != null && !m.isIdentity() ? m.fieldDesc(named, name) : null;
            Field f = desc != null ? declaredField(c, runtime, desc) : declaredField(c, runtime);
            if (f == null && !runtime.equals(name) && (named == null || m.isIdentity())) f = declaredField(c, name);
            if (f != null) {
                access(f);
                return f;
            }
            if (c.getSuperclass() != null) todo.add(c.getSuperclass());
            for (Class<?> i : c.getInterfaces()) todo.add(i);
        }
        return null;
    }

    /** Field by name AND type (the obfuscated game reuses names with other types). */
    private static Field declaredField(Class<?> c, String name, String desc) {
        try {
            for (Field f : c.getDeclaredFields()) {
                if (f.getName().equals(name) && descOf(f.getType()).equals(desc)) return f;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    static String descOf(Class<?> c) {
        if (c.isArray()) return "[" + descOf(c.getComponentType());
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

    static String paramDesc(Method me) {
        StringBuilder sb = new StringBuilder("(");
        for (Class<?> p : me.getParameterTypes()) sb.append(descOf(p));
        return sb.append(')').append(descOf(me.getReturnType())).toString();
    }

    private static Field declaredField(Class<?> c, String name) {
        try {
            return c.getDeclaredField(name);
        } catch (Throwable e) {
            return null;
        }
    }

    /** All methods with this Mojang name visible from the class (most specific first). */
    static Method[] methods(Class<?> start, String name) {
        Map<String, Method[]> per = methodCache.get(start);
        if (per == null) {
            per = new ConcurrentHashMap<String, Method[]>();
            methodCache.put(start, per);
        }
        Method[] hit = per.get(name);
        if (hit != null) return hit;
        Method[] found = findMethods(start, name);
        per.put(name, found);
        return found;
    }

    private static Method[] findMethods(Class<?> start, String name) {
        Mappings m = Bridge.mappings();
        List<Method> out = new ArrayList<Method>();
        Set<String> sigs = new HashSet<String>();
        Deque<Class<?>> todo = new ArrayDeque<Class<?>>();
        Set<Class<?>> seen = new HashSet<Class<?>>();
        todo.add(start);
        while (!todo.isEmpty()) {
            Class<?> c = todo.poll();
            if (!seen.add(c)) continue;
            String named = m.classToNamed(internal(c));
            //jogo ofuscado: o mesmo nome curto ("a") serve para vários métodos; casa nome + descritor
            Set<String> exact = null;
            Set<String> names = new LinkedHashSet<String>();
            if (named != null && !m.isIdentity()) {
                exact = new HashSet<String>();
                for (Mappings.MethodEntry e : m.methodsToRuntime(named, name, null)) {
                    if (e.runtimeDesc != null) exact.add(e.runtimeName + e.runtimeDesc);
                    else names.add(e.runtimeName);
                }
            } else {
                names.add(name);
            }
            Method[] declared;
            try {
                declared = c.getDeclaredMethods();
            } catch (Throwable e) {
                declared = new Method[0];
            }
            for (Method me : declared) {
                boolean hit = names.contains(me.getName()) || exact != null && exact.contains(me.getName() + paramDesc(me));
                if (!hit) continue;
                String sig = me.getName() + java.util.Arrays.toString(me.getParameterTypes());
                if (me.isBridge() || !sigs.add(sig)) continue;
                out.add(me);
            }
            if (c.getSuperclass() != null) todo.add(c.getSuperclass());
            for (Class<?> i : c.getInterfaces()) todo.add(i);
        }
        return out.toArray(new Method[0]);
    }

    /** Picks the overload that accepts these arguments (null = none). */
    static <T extends Executable> T pick(T[] candidates, Object[] args) {
        T best = null;
        int bestScore = Integer.MIN_VALUE;
        for (T c : candidates) {
            Class<?>[] p = c.getParameterTypes();
            if (p.length != args.length) continue;
            int score = 0;
            boolean ok = true;
            for (int i = 0; i < p.length; i++) {
                int s = fit(p[i], args[i]);
                if (s < 0) { ok = false; break; }
                score += s;
            }
            if (ok && score > bestScore) {
                best = c;
                bestScore = score;
            }
        }
        return best;
    }

    /** -1 = does not fit; higher = better. */
    private static int fit(Class<?> p, Object a) {
        if (a == null) return p.isPrimitive() ? -1 : 1;
        Class<?> ac = a.getClass();
        if (p.isPrimitive()) {
            Class<?> box = box(p);
            if (box == ac) return 3;
            if (p == boolean.class) return a instanceof Boolean ? 3 : -1;
            if (p == char.class) return a instanceof Character ? 3 : -1;
            return a instanceof Number ? 1 : -1;
        }
        if (p == ac) return 4;
        if (p.isInstance(a)) return 2;
        if (Number.class.isAssignableFrom(box(p)) && a instanceof Number) return 0;
        return -1;
    }

    static Class<?> box(Class<?> p) {
        if (!p.isPrimitive()) return p;
        if (p == int.class) return Integer.class;
        if (p == long.class) return Long.class;
        if (p == float.class) return Float.class;
        if (p == double.class) return Double.class;
        if (p == boolean.class) return Boolean.class;
        if (p == byte.class) return Byte.class;
        if (p == short.class) return Short.class;
        if (p == char.class) return Character.class;
        return Void.class;
    }

    /** Converts numbers to the parameter types (2 -> 2.0 for a double parameter...). */
    static Object[] convert(Class<?>[] types, Object[] args) {
        Object[] out = new Object[args.length];
        for (int i = 0; i < args.length; i++) out[i] = convert(types[i], args[i]);
        return out;
    }

    static Object convert(Class<?> t, Object a) {
        if (!(a instanceof Number)) return a;
        Number n = (Number) a;
        Class<?> b = box(t);
        if (b == Integer.class) return n.intValue();
        if (b == Long.class) return n.longValue();
        if (b == Float.class) return n.floatValue();
        if (b == Double.class) return n.doubleValue();
        if (b == Short.class) return n.shortValue();
        if (b == Byte.class) return n.byteValue();
        return a;
    }

    static void access(AccessibleObject o) {
        try {
            o.setAccessible(true);
        } catch (Throwable ignored) {
            //classe do Java num módulo fechado: usa como pública
        }
    }

    /** The same method declared in a public type (for JDK classes that are not public). */
    static Method publicVersion(Method m) {
        if (Modifier.isPublic(m.getDeclaringClass().getModifiers())) return m;
        Deque<Class<?>> todo = new ArrayDeque<Class<?>>();
        todo.add(m.getDeclaringClass());
        Set<Class<?>> seen = new HashSet<Class<?>>();
        while (!todo.isEmpty()) {
            Class<?> c = todo.poll();
            if (!seen.add(c)) continue;
            if (Modifier.isPublic(c.getModifiers())) {
                try {
                    return c.getMethod(m.getName(), m.getParameterTypes());
                } catch (Throwable ignored) {}
            }
            if (c.getSuperclass() != null) todo.add(c.getSuperclass());
            for (Class<?> i : c.getInterfaces()) todo.add(i);
        }
        return m;
    }

    static Constructor<?>[] constructors(Class<?> c) {
        try {
            return c.getDeclaredConstructors();
        } catch (Throwable e) {
            return new Constructor<?>[0];
        }
    }
}
