package io.github.cfraz89.slipstream

import android.app.Application
import android.graphics.Rect
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class AppOverridesTest {
    private val context get() = RuntimeEnvironment.getApplication()

    private fun cfmoto(address: String): String {
        Mappings.identified(context, DeviceIdentity(null, null, "FA85", null, address = address))
        return address
    }

    @Test
    fun anAppKeepsItsScaleAsItsDevicesChanges() {
        val address = cfmoto("00:00:00:00:02:01")
        AppOverrides.edit(context, address, "maps") { it.copy(scale = 150) }
        AppOverrides.edit(context, address, "music") { it.copy(scale = 75) }
        Mappings.use(context, address, "radio", Mappings.controls(context, address).modes[1].id)
        assertEquals(mapOf("maps" to 150, "music" to 75), AppOverrides.scales(context, address))
        assertEquals("another device's", emptyMap<String, Int>(), AppOverrides.scales(context, cfmoto("00:00:00:00:02:02")))

        DeviceScale.save(context, address, 150)
        assertEquals(mapOf("maps" to 150, "music" to 75), AppOverrides.scales(context, address))
        AppOverrides.edit(context, address, "music") { AppOverride.NONE }
        assertEquals(setOf("maps", "radio"), AppOverrides.all(context, address).keys)
    }

    @Test
    fun anAppWhoseMappingIsDeletedUsesTheDefault() {
        val address = cfmoto("00:00:00:00:02:03")
        val mine = Mappings.add(context, address, Mappings.controls(context, address).modes[1])
        Mappings.use(context, address, "maps", mine.id)
        Mappings.delete(context, mine)
        val controls = Mappings.controls(context, address)
        assertEquals(controls.default, Mappings.used(context, address, controls, "maps"))
    }

    @Test
    fun itsModeOnTheDeviceIsItsOverride() {
        val address = cfmoto("00:00:00:00:02:04")
        AppOverrides.edit(context, address, "maps") { it.copy(scale = 150) }
        Modes.next(context, "maps")
        assertEquals(AppOverride(Mappings.controls(context, address).modes[1].id, 150), AppOverrides.of(context, address, "maps"))
        Modes.next(context, "maps")
        assertEquals(AppOverride(scale = 150), AppOverrides.of(context, address, "maps"))
    }

    @Test
    fun forgettingADeviceForgetsItsApps() {
        val address = cfmoto("00:00:00:00:02:05")
        AppOverrides.edit(context, address, "maps") { it.copy(scale = 150) }
        Devices.forget(context, address)
        assertEquals(emptyMap<String, AppOverride>(), AppOverrides.all(context, address))
    }

    @Test
    fun onlyAppsOnTheDisplayAreShaped() {
        val scaled = TaskShape(360)
        val shapes = AppTasks.shapes(listOf(1 to "maps", 2 to "music", 3 to null), mapOf("maps" to 360), null)
        assertEquals(mapOf(1 to scaled, 2 to TaskShape(), 3 to TaskShape()), shapes)
        assertEquals(mapOf(1 to scaled), AppTasks.changes(shapes, emptyMap()))
        assertEquals(emptyMap<Int, TaskShape>(), AppTasks.changes(shapes, mapOf(1 to scaled)))
        assertEquals("one that left", mapOf(4 to TaskShape()), AppTasks.changes(shapes, mapOf(1 to scaled, 4 to scaled)))
    }

    @Test
    fun anImmersiveAppMakesRoomOnlyInFront() {
        val short = Rect(0, 0, 1280, 690)
        val immersive = ImmersiveApps(setOf("maps", "video"), short, "home")
        fun shapes(vararg apps: String) = AppTasks.shapes(apps.withIndex().map { (i, app) -> i to app }, mapOf("maps" to 360), immersive)
        assertEquals(mapOf(0 to TaskShape(360, short), 1 to TaskShape()), shapes("maps", "video"))
        assertEquals(mapOf(0 to TaskShape(bounds = short), 1 to TaskShape(360)), shapes("video", "maps"))
        assertEquals(mapOf(0 to TaskShape(), 1 to TaskShape(360)), shapes("music", "maps"))
    }

    @Test
    fun homeGoesRightBehindAnImmersiveApp() {
        fun behind(vararg tasks: String?) = AppTasks.behindHome(tasks.toList(), "home")
        assertEquals(emptyList<Int>(), behind("maps", "home", "music"))
        assertEquals("in their order", listOf(1, 2, 4), behind("maps", "music", null, "home", "video"))
        assertEquals(emptyList<Int>(), behind("maps", "music"))
    }
}
