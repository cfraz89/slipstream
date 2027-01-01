package io.github.cfraz89.slipstream.hidden

import android.app.ActivityManager.RecentTaskInfo
import android.content.AttributionSource
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Point
import android.graphics.Rect
import android.hardware.HardwareBuffer
import android.hardware.display.VirtualDisplay
import android.hardware.display.VirtualDisplayConfig
import android.media.AudioAttributes
import android.media.AudioFormat
import android.net.wifi.WifiInfo
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.view.InputEvent
import android.view.SurfaceControl
import java.util.concurrent.Executor

// Hidden platform types, as Hidden reaches them. Members are named as in AOSP.

interface ActivityTaskManager {
    fun getService(): IActivityTaskManager

    companion object : ActivityTaskManager by Hidden.statics("android.app.ActivityTaskManager")
}

interface IWifiManager {
    fun getConnectionInfo(callingPackage: String, callingFeatureId: String?): WifiInfo?
}

interface IActivityTaskManager {
    fun getAllRootTaskInfosOnDisplay(displayId: Int): List<RootTaskInfo>
    fun moveRootTaskToDisplay(taskId: Int, displayId: Int)
    fun getWindowOrganizerController(): IWindowOrganizerController
    /** Android 14 to 16. */
    fun takeTaskSnapshot(taskId: Int, updateCache: Boolean): TaskSnapshot?
    /** Android 13. */
    fun takeTaskSnapshot(taskId: Int): TaskSnapshot?
    /** The one Android keeps for the phone's recents. Android 14 QPR2 to 16. */
    fun getTaskSnapshot(taskId: Int, lowResolution: Boolean): TaskSnapshot?
    /** Android 13 to 14 QPR1. */
    fun getTaskSnapshot(taskId: Int, lowResolution: Boolean, takeIfNeeded: Boolean): TaskSnapshot?
    fun getRecentTasks(max: Int, flags: Int, userId: Int): ParceledListSlice

    /** Takes an ITaskStackListener, as does [unregisterTaskStackListener]. */
    fun registerTaskStackListener(listener: Any)
    fun unregisterTaskStackListener(listener: Any)
}

interface ParceledListSlice {
    fun getList(): List<RecentTaskInfo>
}

/** From Android 17. */
interface TaskSnapshotManager {
    fun takeTaskSnapshot(taskId: Int, updateCache: Boolean): TaskSnapshot?
    fun getTaskSnapshot(taskId: Int, resolution: Int): TaskSnapshot?

    interface Statics {
        fun getInstance(): TaskSnapshotManager
    }

    companion object : Statics by Hidden.statics("android.window.TaskSnapshotManager")
}

interface TaskSnapshot {
    /** Null from Android 17. */
    fun getHardwareBuffer(): HardwareBuffer?
    /** From Android 17. */
    fun wrapToBitmap(): Bitmap?
    /** False for a stand-in, where the app forbids it. */
    fun isRealSnapshot(): Boolean
}

interface IWindowOrganizerController {
    fun applyTransaction(t: Any): Any?
    fun getTaskOrganizerController(): ITaskOrganizerController
}

/** As of Android 17. */
interface ITaskOrganizerController {
    /** Takes a TaskCreationParams. */
    fun createTask(params: Any): TaskAppearedInfo?
    /** Top first. */
    fun getChildTasks(parent: Any, activityTypes: IntArray?): List<RootTaskInfo>?
}

interface TaskAppearedInfo {
    fun getTaskInfo(): RootTaskInfo
    fun getLeash(): SurfaceControl
}

/** From Android 17. */
object TaskCreationParams {
    const val BUILDER = "android.window.TaskCreationParams\$Builder"

    interface Builder {
        fun setDisplayId(displayId: Int): Builder
        fun setWindowingMode(windowingMode: Int): Builder
        fun build(): Any
    }
}

const val WINDOWING_MODE_UNDEFINED = 0
const val WINDOWING_MODE_FULLSCREEN = 1
const val WINDOWING_MODE_MULTI_WINDOW = 6

interface WindowContainerTransaction {
    fun reorder(container: Any, onTop: Boolean): Any
    fun reorder(container: Any, onTop: Boolean, includingParents: Boolean): Any
    /** No [parent] is the display. */
    fun reparent(child: Any, parent: Any?, onTop: Boolean): Any
    /** Zero gives [container] its display's again. */
    fun setDensityDpi(container: Any, densityDpi: Int): Any
    fun setWindowingMode(container: Any, windowingMode: Int): Any
    /** Empty gives [container] its parent's again. */
    fun setBounds(container: Any, bounds: Rect): Any
    // addInsetsSource by release; use addInsets.
    /** Android 16. */
    fun addInsetsSource(receiver: Any, owner: IBinder, index: Int, type: Int, frame: Rect, boundingRects: Array<Any>?, flags: Int): Any
    /** Android 15. */
    fun addInsetsSource(receiver: Any, owner: IBinder, index: Int, type: Int, frame: Rect, boundingRects: Array<Any>?): Any
    /** Android 14. */
    fun addInsetsSource(receiver: Any, owner: IBinder, index: Int, type: Int, frame: Rect): Any
    fun removeInsetsSource(receiver: Any, owner: IBinder, index: Int, type: Int): Any

    companion object {
        private const val NAME = "android.window.WindowContainerTransaction"
        /** InsetsSource's: apps draw none behind the navigation bar. */
        private const val FLAG_SUPPRESS_SCRIM = 1

        fun new(): WindowContainerTransaction = Hidden.new(NAME)

        /** With the TaskRoom it may be in. */
        fun WindowContainerTransaction.toTop(task: Any) {
            if (Build.VERSION.SDK_INT > Build.VERSION_CODES.BAKLAVA) reorder(task, true, true) else reorder(task, true)
        }

        private val addsWith by lazy {
            Hidden.type(NAME).methods.filter { it.name == "addInsetsSource" }.maxOf { it.parameterTypes.size }
        }

        /** [type] is a WindowInsets.Type; [frame] is in display coordinates, and counts only from an edge. */
        fun WindowContainerTransaction.addInsets(receiver: Any, owner: IBinder, type: Int, frame: Rect) {
            when (addsWith) {
                7 -> addInsetsSource(receiver, owner, 0, type, frame, null, FLAG_SUPPRESS_SCRIM)
                6 -> addInsetsSource(receiver, owner, 0, type, frame, null)
                else -> addInsetsSource(receiver, owner, 0, type, frame)
            }
        }
    }
}

/** A [RootTaskInfo.topActivityType]. */
const val ACTIVITY_TYPE_STANDARD = 1

interface RootTaskInfo {
    /** A WindowContainerToken. */
    val token: Any
    val taskId: Int
    val displayId: Int
    val topActivityType: Int
    val baseIntent: Intent
    val baseActivity: ComponentName?
    val topActivity: ComponentName?
    val bounds: Rect
    /** Once drawn. */
    val isVisible: Boolean
    /** By the tasks' order, drawn or not. */
    val visible: Boolean
    fun getWindowingMode(): Int
}

interface ActivityManager {
    fun getService(): IActivityManager

    companion object : ActivityManager by Hidden.statics("android.app.ActivityManager")
}

interface IActivityManager {
    /** Uncached, unlike Context's. */
    fun checkPermission(permission: String, pid: Int, uid: Int): Int
    fun getContentProviderExternal(name: String, userId: Int, token: IBinder?, tag: String?): ContentProviderHolder?
    fun removeContentProviderExternalAsUser(name: String, token: IBinder?, userId: Int)
}

interface ContentProviderHolder {
    val provider: IContentProvider
}

interface IContentProvider {
    fun call(source: AttributionSource, authority: String, method: String, arg: String?, extras: Bundle?): Bundle?
}

interface ActivityThread {
    fun getSystemContext(): Context

    interface Statics {
        fun systemMain(): ActivityThread
        fun initializeMainlineModules()
    }

    companion object : Statics by Hidden.statics("android.app.ActivityThread")
}

interface IWindowManager {
    fun setDisplayImePolicy(displayId: Int, imePolicy: Int)
}

/** InputManagerGlobal from Android 14; InputManager before. */
interface InputManagerGlobal {
    fun injectInputEvent(event: InputEvent, mode: Int): Boolean

    interface Statics {
        fun getInstance(): InputManagerGlobal
    }

    companion object : Statics by (
        try {
            Hidden.statics<Statics>("android.hardware.input.InputManagerGlobal")
        } catch (e: HiddenApiException) {
            Hidden.statics("android.hardware.input.InputManager")
        }
    )
}

interface HiddenInputEvent {
    fun setDisplayId(displayId: Int)
}

interface HiddenBluetoothDevice {
    fun connect(): Int
    fun disconnect(): Int
    fun isConnected(): Boolean
    fun removeBond(): Boolean
}

interface HiddenAudioManager {
    fun registerAudioPolicy(policy: Any): Int
    fun unregisterAudioPolicy(policy: Any)
}

interface HiddenAudioAttributesBuilder {
    fun setInternalCapturePreset(preset: Int): Any
    fun addTag(tag: String): Any
}

interface HiddenAudioRecordBuilder {
    fun setAudioAttributes(attributes: AudioAttributes): Any
}

interface AudioMixingRuleBuilder {
    fun addMixRule(rule: Int, property: Any): Any
    fun build(): Any
}

interface AudioMixBuilder {
    fun setFormat(format: AudioFormat): Any
    fun setRouteFlags(routeFlags: Int): Any
    fun build(): AudioMix
}

interface AudioMix {
    fun getRegistration(): String
}

interface AudioPolicyBuilder {
    fun addMix(mix: Any): Any
    fun build(): Any
}

interface HiddenWallpaperManager {
    fun getWallpaperFile(which: Int, getCropped: Boolean): ParcelFileDescriptor?
    fun getBitmapCrops(displaySizes: List<Point>, which: Int, originalBitmap: Boolean): List<Rect>?
}

interface VirtualDeviceManager {
    fun createVirtualDevice(associationId: Int, params: Any): VirtualDevice
}

interface VirtualDevice {
    fun createVirtualDisplay(config: VirtualDisplayConfig, executor: Executor?, callback: VirtualDisplay.Callback?): VirtualDisplay?
    fun close()
}

interface VirtualDeviceParamsBuilder {
    fun setLockState(lockState: Int): Any
    fun setDevicePolicy(policyType: Int, devicePolicy: Int): Any
    fun build(): Any
}

interface ICompanionDeviceManager {
    fun getAssociations(callingPackage: String, userId: Int): List<AssociationInfo>
}

interface AssociationInfo {
    fun getId(): Int
    fun getDeviceMacAddress(): Any?
}
