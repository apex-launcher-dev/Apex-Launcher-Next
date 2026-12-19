package com.russoviller.cryogenic.cmod.api;

import android.app.Activity;

import java.util.List;

/** API 4: what a custom Cryo-Mode menu ({@link CryoMenuRenderer}) can use. Main thread. */
public interface CryoMenuHost {
    Activity getActivity();

    /** Buttons of the menu, in order (built-in ones first, then mod ones). */
    List<CryoMenuEntry> getEntries();

    /** Opens the entry: shows its panel (drawn by the Launcher) or runs its action. */
    void open(String entryId);

    /** Closes the whole menu. */
    void close();

    /** The style set with CryoGameApi#setMenuStyle (or the default one). */
    CryoMenuStyle getStyle();
}
