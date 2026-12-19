package com.russoviller.cryogenic.client.api;

/** API 4: what a hook callback sees and can change. */
public interface CryoCallback {
    /** The object whose method was called (null for static methods). */
    Object self();

    /** {@link #self()} wrapped to read it with Mojang names. */
    Ref selfRef();

    /** Arguments of the call (boxed). */
    Object[] args();

    Object arg(int index);

    /** Argument wrapped in a {@link Ref}. */
    Ref argRef(int index);

    /**
     * HEAD: replaces an argument before the method runs (like Mixin @ModifyArg): numbers are
     * converted to the parameter type; objects must be of the same class as the original.
     */
    void setArg(int index, Object value);

    /** Runtime name of the hooked method. */
    String methodName();

    /** HEAD: stops the method (void methods, or returns the default value 0/false/null). */
    void cancel();

    /** HEAD: stops the method and returns this value. */
    void cancel(Object returnValue);

    boolean isCancelled();

    /** RETURN: the value the method is returning (boxed; null for void). */
    Object getReturnValue();

    /** RETURN: replaces the returned value (it must fit the method type). */
    void setReturnValue(Object value);
}
