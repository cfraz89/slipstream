package io.github.cfraz89.slipstream;

oneway interface ITopListener {
    /** Null once nothing's left on the display. */
    void topChanged(String app);
}
