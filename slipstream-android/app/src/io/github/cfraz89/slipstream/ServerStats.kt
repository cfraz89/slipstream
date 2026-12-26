package io.github.cfraz89.slipstream

/** The shell server's part of a stream's log line. */
class ServerStats {
    private var refused = 0
    private var slowestCheck = 0L

    /** Android refused a touch. */
    @Synchronized
    fun refused() {
        refused++
    }

    /** The display's tasks, in [ms]. */
    @Synchronized
    fun checked(ms: Long) {
        slowestCheck = maxOf(slowestCheck, ms)
    }

    /** What happened since the last call. */
    @Synchronized
    fun take(): String = "slowest task check $slowestCheck ms, $refused touches refused".also {
        refused = 0
        slowestCheck = 0
    }
}
