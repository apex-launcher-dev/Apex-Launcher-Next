package com.russoviller.cryogenic.cmod.api;

import android.view.View;

/**
 * API 4: replaces the whole Cryo-Mode menu (the bottom dock with the wings) with your own View.
 * The Launcher still draws the scrim behind it, the panels of the entries and handles the back
 * button. Register it with {@link CryoGameApi#setMenuRenderer}.
 */
public interface CryoMenuRenderer {
    /**
     * Creates the menu View each time the menu opens. Read the buttons from
     * {@link CryoMenuHost#getEntries()} and call {@link CryoMenuHost#open} when one is tapped.
     */
    View createMenu(CryoMenuHost host);

    /** The menu closed (the View is being removed). */
    default void onMenuClosed() {}
}
