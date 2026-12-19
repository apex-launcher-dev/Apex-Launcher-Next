package com.russoviller.cryogenic.client.api;

/** API 4: an item stack read from the game (armor, hands). Empty slot: {@link #isEmpty()}. */
public final class CryoItem {
    public static final CryoItem EMPTY = new CryoItem("", 0, 0, 0);

    /** Registry id, e.g. "minecraft:diamond_sword" ("" = empty). */
    public final String id;
    public final int count;
    /** Damage taken (0 = new). */
    public final int damage;
    /** Max damage (0 = the item has no durability). */
    public final int maxDamage;

    public CryoItem(String id, int count, int damage, int maxDamage) {
        this.id = id == null ? "" : id;
        this.count = count;
        this.damage = damage;
        this.maxDamage = maxDamage;
    }

    public boolean isEmpty() { return id.isEmpty() || count <= 0; }

    /** The item wears out (armor, tools, weapons). */
    public boolean hasDurability() { return maxDamage > 0; }

    /** Uses left (maxDamage - damage), or 0. */
    public int getDurability() { return maxDamage > 0 ? Math.max(0, maxDamage - damage) : 0; }

    /** Durability left from 0 to 1 (1 for items without durability). */
    public float getDurabilityFraction() { return maxDamage > 0 ? getDurability() / (float) maxDamage : 1f; }

    /** "diamond_sword" (id without the namespace). */
    public String getPath() {
        int i = id.indexOf(':');
        return i >= 0 ? id.substring(i + 1) : id;
    }

    @Override public String toString() { return isEmpty() ? "empty" : id + " x" + count + (maxDamage > 0 ? " (" + getDurability() + "/" + maxDamage + ")" : ""); }
}
