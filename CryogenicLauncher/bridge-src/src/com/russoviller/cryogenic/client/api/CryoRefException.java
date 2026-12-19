package com.russoviller.cryogenic.client.api;

/** API 4: a field/method/class name that does not exist in the running game. */
public class CryoRefException extends RuntimeException {
    public CryoRefException(String message) {
        super(message);
    }

    public CryoRefException(String message, Throwable cause) {
        super(message, cause);
    }
}
