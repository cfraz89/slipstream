package io.github.cfraz89.slipstream

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.util.Log

/** Starts the server after a boot or an update, retrying until it's up. */
class ServerJob : JobService() {
    companion object {
        private const val TAG = "slipstream"
        private const val ID = 47231
        private const val BACKOFF_MS = 30_000L

        /** With [wifi], waits for it, as wireless debugging needs it where adb's classic port is closed. */
        fun schedule(context: Context, wifi: Boolean = true) {
            if (!ServerStarter.paired(context)) return
            val builder = JobInfo.Builder(ID, ComponentName(context, ServerJob::class.java))
                .setBackoffCriteria(BACKOFF_MS, JobInfo.BACKOFF_POLICY_LINEAR)
            if (wifi) builder.setRequiredNetwork(ServerWifi.request)
            context.getSystemService(JobScheduler::class.java).schedule(builder.build())
        }
    }

    override fun onStartJob(params: JobParameters): Boolean {
        Thread({
            val started = ServerStarter.start(applicationContext)
            val error = ServerStarter.lastError?.text(inEnglish())
            Log.i(TAG, if (started) "Started the server in the background" else "Background start failed: $error")
            jobFinished(params, !started && ServerStarter.paired(applicationContext))
        }, "slipstream-server-job").start()
        return true
    }

    override fun onStopJob(params: JobParameters) = true
}

/** While listening, a Wi-Fi join can beat the scheduled job, even with a VPN as the default network. */
class ServerWifi(private val manager: ConnectivityManager, private val handler: Handler, private val joined: () -> Unit) {
    companion object {
        val request: NetworkRequest = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
    }

    private var callback: ConnectivityManager.NetworkCallback? = null

    fun watch(waiting: Boolean) {
        if (waiting == (callback != null)) return
        if (waiting) {
            val listener = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (callback === this) joined()
                }
            }
            callback = listener
            manager.registerNetworkCallback(request, listener, handler)
        } else {
            callback?.let(manager::unregisterNetworkCallback)
            callback = null
        }
    }
}
