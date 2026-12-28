package io.github.cfraz89.slipstream

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/** Runs [onChange] on [handler] at the start and whenever what [read] returns, from [shared] state, changes. */
class SharedWatch<T>(handler: Handler, read: () -> T, onChange: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val sending = AtomicBoolean()

    /** Compose announces writes only once the process has had a UI. */
    private val writes = Snapshot.registerGlobalWriteObserver {
        if (sending.compareAndSet(false, true)) {
            main.post {
                sending.set(false)
                Snapshot.sendApplyNotifications()
            }
        }
    }
    private val scope = CoroutineScope(handler.asCoroutineDispatcher()).apply {
        launch { snapshotFlow(read).collect { onChange() } }
    }

    fun stop() {
        writes.dispose()
        scope.cancel()
    }
}
