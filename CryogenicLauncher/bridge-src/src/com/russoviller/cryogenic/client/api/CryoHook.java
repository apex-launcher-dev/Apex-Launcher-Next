package com.russoviller.cryogenic.client.api;

/** API 4: a registered hook. */
public interface CryoHook {
    /** True once at least one game method received this hook. */
    boolean isApplied();

    /** Turns the hook on/off without re-transforming the class (off = the callback is skipped). */
    void setEnabled(boolean enabled);

    boolean isEnabled();

    /** Removes the callback (the injected call stays, but does nothing). */
    void remove();
}
