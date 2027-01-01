package io.github.cfraz89.slipstream

import android.app.Application
import android.content.ComponentName
import io.github.cfraz89.slipstream.launcher.ShortcutStore
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class FirstFavouritesTest {
    private val context = RuntimeEnvironment.getApplication()

    private fun main(app: String) = ComponentName(app, "$app.Main")

    @Test
    fun theMostUsedThatCanBeOpenedArePicked() {
        val used = listOf("home", "maps", "keyboard", "music", "chat", "mail", "web")
        val picked = FirstFavourites.pick(used, setOf("home")) { app -> main(app).takeIf { app != "keyboard" } }
        assertEquals(listOf("maps", "music", "chat", "mail").map(::main), picked)
    }

    @Test
    fun onlyOnesNeverChosenAreSuggested() {
        ShortcutStore.suggest(context, emptyList())
        ShortcutStore.suggest(context, listOf(main("maps")))
        assertEquals(listOf(main("maps")), ShortcutStore.all(context))
        ShortcutStore.suggest(context, listOf(main("music")))
        assertEquals(listOf(main("maps")), ShortcutStore.all(context))
        ShortcutStore.setAll(context, emptyList())
        ShortcutStore.suggest(context, listOf(main("music")))
        assertEquals("the user wants none", emptyList<ComponentName>(), ShortcutStore.all(context))
    }
}
