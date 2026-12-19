package com.russoviller.cryogenic.client.api;

/**
 * API 4: an entity of the world read by the bridge (players, mobs, items...). Positions are
 * already smoothed for the current frame (same as the rendered model), so effects drawn on them
 * with the world methods of {@link CryoCanvas} follow the entity without shaking.
 */
public final class CryoEntity {
    /** The game object (read more with Mojang names: ref.call("isSprinting")...). */
    public final Ref ref;
    /** UUID as text (players: the account UUID, the key for cosmetics). */
    public final String uuid;
    /** Entity type, e.g. "minecraft:player", "minecraft:zombie", "minecraft:item". */
    public final String type;
    /** Shown name (player name, custom name or the type name). */
    public final String name;
    public final double x, y, z;
    /** Size of the hit box in blocks. */
    public final float width, height;
    /** Health (0 for entities without health). */
    public final float health, maxHealth;
    /** Ticks left of the red "hurt" flash (10..0, 0 = not hurt now). */
    public final int hurtTime;
    public final boolean isPlayer;
    /** True for the player of this phone. */
    public final boolean isSelf;
    public final boolean onGround;
    /** Body rotation in degrees (where the model faces). */
    public final float bodyYaw;

    public CryoEntity(Ref ref, String uuid, String type, String name, double x, double y, double z, float width, float height,
                      float health, float maxHealth, int hurtTime, boolean isPlayer, boolean isSelf, boolean onGround, float bodyYaw) {
        this.ref = ref;
        this.uuid = uuid;
        this.type = type;
        this.name = name;
        this.x = x;
        this.y = y;
        this.z = z;
        this.width = width;
        this.height = height;
        this.health = health;
        this.maxHealth = maxHealth;
        this.hurtTime = hurtTime;
        this.isPlayer = isPlayer;
        this.isSelf = isSelf;
        this.onGround = onGround;
        this.bodyYaw = bodyYaw;
    }

    /** Distance in blocks to a point. */
    public double distanceTo(double px, double py, double pz) {
        double dx = x - px, dy = y - py, dz = z - pz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    @Override public String toString() { return type + " \"" + name + "\" at " + Math.round(x) + " " + Math.round(y) + " " + Math.round(z); }
}
