package com.russoviller.cryogenic.client.bridge;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Link with the Launcher (Android side, same phone process group) over a local socket.
 * One line per message, fields separated by TAB (escaped). Messages keep their order; drawing
 * frames only keep the latest one per layer (never pile up).
 */
final class Link {
    private final int port;
    private final String token;
    private volatile Socket socket;
    private volatile OutputStream out;
    private final BlockingQueue<String> queue = new ArrayBlockingQueue<String>(2048);
    private final Map<String, String> frames = new LinkedHashMap<String, String>();
    private final Object signal = new Object();
    volatile boolean linked;

    Link(int port, String token) {
        this.port = port;
        this.token = token;
    }

    void start() {
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                loop();
            }
        }, "CryoBridge-link");
        t.setDaemon(true);
        t.start();
    }

    private void loop() {
        int attempt = 0;
        while (attempt++ < 40) {
            try {
                Socket s = new Socket();
                s.connect(new InetSocketAddress("127.0.0.1", port), 3000);
                s.setTcpNoDelay(true);
                socket = s;
                out = s.getOutputStream();
                writeNow(line("HELLO", token, Config.VERSION, Bridge.namespace(), Bridge.config.mc));
                linked = true;
                Stats.INSTANCE.resend();
                Bridge.log("Linked with the Launcher");
                Thread w = new Thread(new Runnable() {
                    @Override public void run() {
                        writer();
                    }
                }, "CryoBridge-write");
                w.setDaemon(true);
                w.start();
                reader(s);
                return;
            } catch (Throwable e) {
                linked = false;
                try { Thread.sleep(500); } catch (InterruptedException ignored) { return; }
            }
        }
        Bridge.log("Launcher link not available");
    }

    private void reader(Socket s) throws Exception {
        BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
        String l;
        while ((l = in.readLine()) != null) {
            String[] p = split(l);
            if (p.length >= 4 && "M".equals(p[0])) {
                ClientImpl c = Bridge.client(p[1]);
                if (c != null) c.deliver(p[2], p[3]);
            } else if (p.length >= 4 && "MOD".equals(p[0])) {
                //módulo ligado/desligado no menu Cryo-Mode
                ClientImpl c = Bridge.client(p[1]);
                if (c != null) c.moduleChanged(p[2], "1".equals(p[3]));
            } else if (p.length >= 3 && ("CMD".equals(p[0]) || "CHAT".equals(p[0]))) {
                //botões das skins do menu: comando/mensagem como o jogador
                ClientImpl c = Bridge.systemClient();
                if ("CMD".equals(p[0])) c.sendCommand(p[2]);
                else c.sendChat(p[2]);
            } else if (p.length >= 2 && "STATS".equals(p[0])) {
                Stats.INSTANCE.publish = "1".equals(p[1]);
            } else if (p.length >= 5 && "SET".equals(p[0])) {
                ClientImpl c = Bridge.client(p[1]);
                if (c != null) c.settingChanged(p[2], p[3], p[4]);
            }
        }
        linked = false;
        Bridge.log("Launcher link closed");
    }

    private void writer() {
        try {
            while (socket != null && !socket.isClosed()) {
                String msg = queue.poll(16, TimeUnit.MILLISECONDS);
                StringBuilder batch = new StringBuilder();
                if (msg != null) {
                    batch.append(msg).append('\n');
                    String more;
                    while ((more = queue.poll()) != null) batch.append(more).append('\n');
                }
                synchronized (frames) {
                    if (!frames.isEmpty()) {
                        for (String f : frames.values()) batch.append(f).append('\n');
                        frames.clear();
                    }
                }
                if (batch.length() > 0) writeNow(batch.toString());
            }
        } catch (Throwable e) {
            linked = false;
        }
    }

    private void writeNow(String text) throws Exception {
        OutputStream o = out;
        if (o == null) return;
        if (!text.endsWith("\n")) text = text + "\n";
        o.write(text.getBytes(StandardCharsets.UTF_8));
        o.flush();
    }

    void sendMessage(String modId, String channel, String message) {
        queue.offer(line("M", modId, channel, message));
    }

    void sendLog(String modId, String message) {
        queue.offer(line("LOG", modId, message));
    }

    void sendState(String state, String detail) {
        queue.offer(line("STATE", state, detail));
    }

    void sendFrame(String modId, String layer, String ops) {
        synchronized (frames) {
            frames.put(modId + "\u0000" + layer, line("D", modId, layer, ops));
        }
    }

    /** Game info for the HUD widgets: only the newest line matters (never piles up). */
    void sendStats(String line) {
        synchronized (frames) {
            frames.put("\u0001stats", line);
        }
    }

    void sendLayerVisible(String modId, String layer, boolean visible) {
        queue.offer(line("V", modId, layer, visible ? "1" : "0"));
    }

    // ------------------------------------------------------------------ format

    static String line(String... fields) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < fields.length; i++) {
            if (i > 0) sb.append('\t');
            escape(sb, fields[i] == null ? "" : fields[i]);
        }
        return sb.toString();
    }

    static void escape(StringBuilder sb, String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\': sb.append("\\\\"); break;
                case '\t': sb.append("\\t"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                default: sb.append(c);
            }
        }
    }

    static String[] split(String l) {
        java.util.List<String> out = new java.util.ArrayList<String>(4);
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < l.length(); i++) {
            char c = l.charAt(i);
            if (c == '\t') {
                out.add(cur.toString());
                cur.setLength(0);
            } else if (c == '\\' && i + 1 < l.length()) {
                char n = l.charAt(++i);
                cur.append(n == 't' ? '\t' : n == 'n' ? '\n' : n == 'r' ? '\r' : n);
            } else {
                cur.append(c);
            }
        }
        out.add(cur.toString());
        return out.toArray(new String[0]);
    }
}
