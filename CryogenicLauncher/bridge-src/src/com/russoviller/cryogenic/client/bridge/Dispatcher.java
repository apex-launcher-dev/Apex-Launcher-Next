package com.russoviller.cryogenic.client.bridge;

import com.russoviller.cryogenic.client.api.CryoCallback;
import com.russoviller.cryogenic.client.api.Ref;

/**
 * Called by the code injected in the game methods.
 *
 * <p>The game classes may live in a class loader that cannot see the bridge (Fabric Knot hides the
 * classpath, Forge uses module layers). So the injected code only touches JDK types: it reads
 * this object from System.getProperties() under {@link #PROPERTY} and calls it as a
 * java.util.function.Function with an Object[] payload:
 * {kind (0 HEAD / 1 RETURN), id, self, args, method, value, returnSort}.
 * HEAD returns null to go on, or Object[]{value} to cancel; RETURN returns the (new) value, already
 * boxed in the right wrapper for primitive return types.</p>
 */
public final class Dispatcher implements java.util.function.Function<Object, Object> {
    static final String PROPERTY = "cryo.client.hooks";
    static final Dispatcher INSTANCE = new Dispatcher();

    private Dispatcher() {}

    static void install() {
        System.getProperties().put(PROPERTY, INSTANCE);
    }

    @Override
    public Object apply(Object payload) {
        Object[] p = (Object[]) payload;
        int kind = (Integer) p[0];
        int id = (Integer) p[1];
        String sort = (String) p[6];
        if (kind == 0) {
            Object r = head(id, p[2], (Object[]) p[3], (String) p[4]);
            if (r == CONTINUE) return null;
            return new Object[]{box(sort, r)};
        }
        return box(sort, ret(p[5], id, p[2], (Object[]) p[3], (String) p[4]));
    }

    /** Puts the value in the wrapper the injected code unboxes (never null for primitives). */
    static Object box(String sort, Object v) {
        if (sort == null || sort.isEmpty()) return v;
        switch (sort.charAt(0)) {
            case 'Z': return unboxBoolean(v);
            case 'C': return (char) unboxInt(v);
            case 'B': return (byte) unboxInt(v);
            case 'S': return (short) unboxInt(v);
            case 'I': return unboxInt(v);
            case 'J': return unboxLong(v);
            case 'F': return unboxFloat(v);
            case 'D': return unboxDouble(v);
            default: return v;
        }
    }

    /** Returned by {@link #head} when the method must go on. */
    public static final Object CONTINUE = new Object();

    private static volatile HookSpec[] hooks = new HookSpec[64];

    static synchronized int register(HookSpec spec) {
        HookSpec[] cur = hooks;
        int id = spec.id;
        if (id >= cur.length) {
            HookSpec[] next = new HookSpec[Math.max(cur.length * 2, id + 1)];
            System.arraycopy(cur, 0, next, 0, cur.length);
            cur = next;
        }
        cur[id] = spec;
        hooks = cur;
        return id;
    }

    static HookSpec get(int id) {
        HookSpec[] cur = hooks;
        return id >= 0 && id < cur.length ? cur[id] : null;
    }

    public static Object head(int id, Object self, Object[] args, String method) {
        HookSpec h = get(id);
        if (h == null || !h.active()) return CONTINUE;
        Info info = new Info(self, args, method, null);
        h.fire(info);
        return info.cancelled ? info.returnValue : CONTINUE;
    }

    public static Object ret(Object value, int id, Object self, Object[] args, String method) {
        HookSpec h = get(id);
        if (h == null || !h.active()) return value;
        Info info = new Info(self, args, method, value);
        h.fire(info);
        return info.returnValue;
    }

    // ------------------------------------------------------------------ unboxing helpers (null = 0)

    public static int unboxInt(Object o) {
        if (o instanceof Number) return ((Number) o).intValue();
        if (o instanceof Character) return (Character) o;
        if (o instanceof Boolean) return ((Boolean) o) ? 1 : 0;
        return 0;
    }

    public static long unboxLong(Object o) {
        return o instanceof Number ? ((Number) o).longValue() : 0L;
    }

    public static float unboxFloat(Object o) {
        return o instanceof Number ? ((Number) o).floatValue() : 0f;
    }

    public static double unboxDouble(Object o) {
        return o instanceof Number ? ((Number) o).doubleValue() : 0d;
    }

    public static boolean unboxBoolean(Object o) {
        if (o instanceof Boolean) return (Boolean) o;
        if (o instanceof Number) return ((Number) o).intValue() != 0;
        return false;
    }

    static final class Info implements CryoCallback {
        private final Object self;
        private final Object[] args;
        private final String method;
        boolean cancelled;
        Object returnValue;

        Info(Object self, Object[] args, String method, Object value) {
            this.self = self;
            this.args = args == null ? new Object[0] : args;
            this.method = method;
            this.returnValue = value;
        }

        @Override public Object self() { return self; }
        @Override public Ref selfRef() { return Ref.of(self); }
        @Override public Object[] args() { return args; }
        @Override public Object arg(int index) { return index >= 0 && index < args.length ? args[index] : null; }
        @Override public Ref argRef(int index) { return Ref.of(arg(index)); }
        @Override public String methodName() { return method; }
        @Override public void cancel() { cancelled = true; returnValue = null; }
        @Override public void cancel(Object value) { cancelled = true; returnValue = value; }
        @Override public boolean isCancelled() { return cancelled; }
        @Override public Object getReturnValue() { return returnValue; }

        @Override public void setArg(int index, Object value) {
            if (index < 0 || index >= args.length) throw new IndexOutOfBoundsException("argument " + index);
            Object old = args[index];
            Object v = value instanceof Ref ? ((Ref) value).raw() : value;
            //primitivos: o mesmo tipo de caixa do original (nunca null)
            if (old instanceof Integer) v = unboxInt(v);
            else if (old instanceof Float) v = unboxFloat(v);
            else if (old instanceof Double) v = unboxDouble(v);
            else if (old instanceof Long) v = unboxLong(v);
            else if (old instanceof Boolean) v = unboxBoolean(v);
            else if (old instanceof Byte) v = (byte) unboxInt(v);
            else if (old instanceof Short) v = (short) unboxInt(v);
            else if (old instanceof Character) v = (char) unboxInt(v);
            else if (v != null && old != null && !old.getClass().isInstance(v)
                && !(old.getClass().getSuperclass() != null && old.getClass().getSuperclass().isInstance(v))) {
                throw new IllegalArgumentException("argument " + index + " must be a " + old.getClass().getName() + ", not " + v.getClass().getName());
            }
            args[index] = v;
        }
        @Override public void setReturnValue(Object value) { returnValue = value; }
    }
}
