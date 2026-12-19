package com.russoviller.cryogenic.client.api;

/** API 4: an active effect of the player (speed, strength...). */
public final class CryoEffect {
    /** Registry id, e.g. "minecraft:speed". */
    public final String id;
    /** 0 = level I, 1 = level II... */
    public final int amplifier;
    /** Ticks left (20 per second), -1 = infinite. */
    public final int duration;

    public CryoEffect(String id, int amplifier, int duration) {
        this.id = id == null ? "" : id;
        this.amplifier = amplifier;
        this.duration = duration;
    }

    public String getPath() {
        int i = id.indexOf(':');
        return i >= 0 ? id.substring(i + 1) : id;
    }

    /** "1:23" ("**:**" when infinite). */
    public String getDurationText() {
        if (duration < 0) return "**:**";
        int s = duration / 20;
        return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
    }

    @Override public String toString() { return id + " " + (amplifier + 1) + " " + getDurationText(); }
}
