package io.github.cfraz89.slipstream

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import java.util.Locale

/** Copy put together before it's known where, and so in which language, it's shown. */
sealed interface Wording {
    fun text(resources: Resources): String

    /** The same in any language: a name, or a message from elsewhere. */
    data class Plain(val text: String) : Wording {
        override fun text(resources: Resources) = text
    }

    /** [args] can be [Wording]s too. */
    data class Of(@StringRes val id: Int, val args: List<Any> = emptyList()) : Wording {
        override fun text(resources: Resources): String =
            if (args.isEmpty()) resources.getString(id)
            else resources.getString(id, *args.map { if (it is Wording) it.text(resources) else it }.toTypedArray())
    }

    /** For the middle of a sentence. */
    data class Lowercase(val of: Wording) : Wording {
        override fun text(resources: Resources) = of.text(resources).lowercase(resources.configuration.locales[0])
    }

    data class Joined(val parts: List<Wording>, val separator: String) : Wording {
        override fun text(resources: Resources) = parts.joinToString(separator) { it.text(resources) }
    }
}

fun wording(@StringRes id: Int, vararg args: Any): Wording = Wording.Of(id, args.toList())

fun Wording.text(context: Context): String = text(context.resources)

@Composable
fun Wording.text(): String = text(LocalResources.current)

/** An exception that can say why to the user. */
interface Worded {
    val reason: Wording
}

/** Why, for the user. */
fun Throwable.reason(): Wording? = (this as? Worded)?.reason ?: message?.let(Wording::Plain)

/** For logs and reports, which are read in English. */
fun Context.inEnglish(): Context =
    createConfigurationContext(Configuration(resources.configuration).apply { setLocale(Locale.ENGLISH) })
