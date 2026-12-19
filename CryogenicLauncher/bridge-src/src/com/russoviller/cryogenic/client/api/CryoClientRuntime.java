package com.russoviller.cryogenic.client.api;

/** Internal: set by the Launcher bridge. Mods do not use it. */
public interface CryoClientRuntime {
    Ref ref(Object object);
    Ref type(String mojangClassName);

    final class Holder {
        public static volatile CryoClientRuntime INSTANCE;
        private Holder() {}
    }
}
