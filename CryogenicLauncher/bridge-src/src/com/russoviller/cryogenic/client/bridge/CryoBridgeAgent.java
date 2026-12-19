package com.russoviller.cryogenic.client.bridge;

import java.lang.instrument.Instrumentation;

/**
 * -javaagent entry: "-javaagent:CryoBridge.jar=/path/to/bridge.cfg". Never stops the game: any
 * error here is only logged.
 */
public final class CryoBridgeAgent {
    private CryoBridgeAgent() {}

    public static void premain(String args, Instrumentation inst) {
        try {
            Bridge.start(args, inst);
        } catch (Throwable t) {
            System.out.println("[CryoBridge] Failed to start: " + t);
            t.printStackTrace(System.out);
        }
    }

    public static void agentmain(String args, Instrumentation inst) {
        premain(args, inst);
    }
}
