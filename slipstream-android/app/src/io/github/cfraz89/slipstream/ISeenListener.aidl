package io.github.cfraz89.slipstream;

/** A {@code Seen}. */
oneway interface ISeenListener {
    /** {@code top} is null once nothing's left on the display. */
    void seen(String top, boolean covered, boolean immersive, in String[] recent);
}
