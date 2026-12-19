package com.russoviller.cryogenic.cmod.api;

import android.view.View;

/** API 4: one page of a {@link CryoClientMenu}. Every method adds a row and returns the page. */
public interface CryoClientMenuPage {

    /** On/off switch saved under key. */
    CryoClientMenuPage toggle(String key, String label, boolean def);

    /** Slider saved under key (float). suffix is shown after the value (e.g. " chunks", "%"). */
    CryoClientMenuPage slider(String key, String label, float min, float max, float def, String suffix);

    /** "&lt; Option &gt;" selector saved under key (index of the option). */
    CryoClientMenuPage choice(String key, String label, String[] options, int def);

    /** A button; the listener gets the key with a null value. */
    CryoClientMenuPage button(String key, String label, String icon);

    /** Highlighted line with an info icon at the end of the page. */
    CryoClientMenuPage info(String text);

    /** Plain text block (title may be null). */
    CryoClientMenuPage text(String title, String body);

    /** Your own View as a row. */
    CryoClientMenuPage custom(View view);

    /** Current value of a control (Boolean, Float or Integer), as saved. */
    Object getValue(String key);

    /** Changes a control (saves it and updates the row; does not call the listener). */
    void setValue(String key, Object value);
}
