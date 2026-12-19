package com.russoviller.cryogenic.client.bridge;

import com.russoviller.cryogenic.client.api.At;
import com.russoviller.cryogenic.client.api.CryoHook;
import com.russoviller.cryogenic.client.api.CryoHookCallback;

import java.util.concurrent.atomic.AtomicInteger;

/** One hook: Mojang target + callback. */
final class HookSpec implements CryoHook {
    private static final AtomicInteger IDS = new AtomicInteger(0);

    final int id = IDS.getAndIncrement();
    final String owner;        // dono do hook (id do mod ou "bridge")
    final String namedClass;   // internal name (Mojang)
    final String method;       // Mojang name
    final String namedDesc;    // null = todas as sobrecargas
    final At at;
    private volatile CryoHookCallback callback;
    private volatile boolean enabled = true;
    volatile boolean applied;
    private int errors;

    HookSpec(String owner, String namedClass, String method, String namedDesc, At at, CryoHookCallback callback) {
        this.owner = owner;
        this.namedClass = namedClass;
        this.method = method;
        this.namedDesc = namedDesc;
        this.at = at;
        this.callback = callback;
    }

    boolean active() {
        return enabled && callback != null;
    }

    void fire(Dispatcher.Info info) {
        CryoHookCallback cb = callback;
        if (cb == null) return;
        try {
            cb.call(info);
        } catch (Throwable t) {
            //erro do mod nunca derruba o jogo; depois de muitos erros o hook desliga
            int n = ++errors;
            if (n <= 5) Bridge.logFor(owner, "Hook " + namedClass.replace('/', '.') + "." + method + " failed: " + t);
            if (n == 200) {
                enabled = false;
                Bridge.logFor(owner, "Hook " + method + " disabled after too many errors");
            }
        }
    }

    @Override public boolean isApplied() { return applied; }
    @Override public void setEnabled(boolean enabled) { this.enabled = enabled; }
    @Override public boolean isEnabled() { return enabled; }
    @Override public void remove() { callback = null; }
}
