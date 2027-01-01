package com.alma.almaedit.edit;

/**
 * Options controlling {@code //paste} behavior.
 *
 * @param ignoreAir    when true, air blocks inside the clipboard do not overwrite target blocks ({@code -a})
 * @param atCopyOrigin when true, pastes back at the original copy origin instead of player feet ({@code -o})
 */
public record PasteOptions(boolean ignoreAir, boolean atCopyOrigin) {
    public static final PasteOptions DEFAULT = new PasteOptions(false, false);
}
