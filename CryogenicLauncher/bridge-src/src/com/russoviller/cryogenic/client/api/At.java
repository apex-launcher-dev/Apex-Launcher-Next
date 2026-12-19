package com.russoviller.cryogenic.client.api;

/** API 4: where a hook runs inside the game method. */
public enum At {
    /** At the start (constructors: right after super()). The callback can cancel the method. */
    HEAD,
    /** Before every return. The callback can read and replace the returned value. */
    RETURN
}
