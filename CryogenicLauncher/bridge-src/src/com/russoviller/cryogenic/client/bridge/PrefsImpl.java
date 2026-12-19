package com.russoviller.cryogenic.client.bridge;

import com.russoviller.cryogenic.client.api.CryoClientPrefs;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.Properties;
import java.util.Set;

/** Same .properties file as the Android side (CryoModPrefs); re-read when it changes. */
final class PrefsImpl implements CryoClientPrefs {
    private final File file;
    private final Properties props = new Properties();
    private long stamp = -1;

    PrefsImpl(File file) {
        this.file = file;
    }

    private void load() {
        long now = file.isFile() ? file.lastModified() ^ file.length() : 0L;
        if (now == stamp) return;
        props.clear();
        if (file.isFile()) {
            try {
                FileInputStream in = new FileInputStream(file);
                try { props.load(in); } finally { in.close(); }
            } catch (Exception ignored) {}
        }
        stamp = now;
    }

    private void write() {
        try {
            file.getParentFile().mkdirs();
            File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
            FileOutputStream out = new FileOutputStream(tmp);
            try { props.store(out, null); } finally { out.close(); }
            if (!tmp.renameTo(file)) {
                file.delete();
                tmp.renameTo(file);
            }
            stamp = file.lastModified() ^ file.length();
        } catch (Exception ignored) {}
    }

    private synchronized String raw(String key) {
        load();
        return props.getProperty(key);
    }

    private synchronized void put(String key, String value) {
        load();
        if (value == null) props.remove(key);
        else props.setProperty(key, value);
        write();
    }

    @Override public String getString(String key, String def) { String v = raw(key); return v != null ? v : def; }
    @Override public int getInt(String key, int def) { try { return Integer.parseInt(raw(key)); } catch (Exception e) { return def; } }
    @Override public float getFloat(String key, float def) { try { return Float.parseFloat(raw(key)); } catch (Exception e) { return def; } }
    @Override public boolean getBoolean(String key, boolean def) {
        String v = raw(key);
        return "true".equals(v) ? true : "false".equals(v) ? false : def;
    }
    @Override public void putString(String key, String value) { put(key, value); }
    @Override public void putInt(String key, int value) { put(key, String.valueOf(value)); }
    @Override public void putFloat(String key, float value) { put(key, String.valueOf(value)); }
    @Override public void putBoolean(String key, boolean value) { put(key, String.valueOf(value)); }
    @Override public boolean contains(String key) { return raw(key) != null; }
    @Override public synchronized Set<String> keys() { load(); return props.stringPropertyNames(); }
}
