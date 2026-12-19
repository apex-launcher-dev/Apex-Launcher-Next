package com.russoviller.cryogenic.client.api;

/**
 * API 4: things that happen to the player of this phone (for effects: hit particles, damage
 * flash, jump circles, landing dust, footsteps...). Game thread. Implement only what you need.
 */
public interface CryoPlayerListener {
    /** The player hit an entity (sword, hand...). */
    default void onAttack(CryoEntity target) {}

    /** The player took damage (amount in health points, 2 = one heart; 0 when unknown). */
    default void onHurt(float amount) {}

    /** The player jumped. */
    default void onJump() {}

    /** The player landed (fall distance in blocks). */
    default void onLand(float fallDistance) {}

    /** About every block walked on the ground (footsteps). */
    default void onStep() {}

    /** An entity near the player was hurt (any cause, including the player's hits). */
    default void onEntityHurt(CryoEntity entity) {}
}
