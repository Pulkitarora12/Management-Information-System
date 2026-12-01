package com.notes.notes.forms.entity;

/**
 * The standard layouts a form can be filled in with. The admin picks one per form; every field
 * in a form shares the available width equally in all of them.
 */
public enum FormLayout {
    VERTICAL("Vertical", "One field per row, like a Google Form. Best for phones and long forms.", 3),
    HORIZONTAL("Horizontal", "Fields wrap left to right: one per row on a phone, up to four on a large screen.", 6),
    TWO_COLUMN("Two columns", "Two fields per row on laptops and monitors, one on a phone.", 4);

    private final String label;
    private final String description;
    private final int thumbBars;

    FormLayout(String label, String description, int thumbBars) {
        this.label = label;
        this.description = description;
        this.thumbBars = thumbBars;
    }

    public String getLabel() {
        return label;
    }

    public String getDescription() {
        return description;
    }

    /** How many little blocks the layout picker draws for this layout. */
    public int getThumbBars() {
        return thumbBars;
    }

    /** Lenient parse for request parameters: anything unknown falls back to VERTICAL. */
    public static FormLayout parse(String value) {
        if (value == null) {
            return VERTICAL;
        }
        try {
            return valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return VERTICAL;
        }
    }
}
