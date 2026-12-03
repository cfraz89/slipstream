package io.github.cfraz89.slipstream

import android.content.Context
import android.view.KeyEvent
import org.json.JSONArray
import org.json.JSONObject

/**
 * The phone remote's grid of labelled buttons. Cells press controller buttons 1 to 16 in reading
 * order. Per profile.
 */
object RemoteButtons {
    data class Grid(val columns: Int, val rows: Int, val labels: List<String>) {
        fun label(index: Int) = labels.getOrNull(index)?.takeIf { it.isNotBlank() } ?: "${index + 1}"
    }

    const val MIN = 1
    /** 4 × 4 is the controller's 16 buttons. */
    const val MAX = 4
    private const val PREF = "remote_buttons"

    fun code(index: Int) = KeyEvent.KEYCODE_BUTTON_1 + index

    fun grid(context: Context): Grid {
        val json = Variant.prefs(context).getString(PREF, null)?.let {
            try {
                JSONObject(it)
            } catch (e: org.json.JSONException) {
                null
            }
        } ?: return Grid(3, 2, emptyList())
        val list = json.optJSONArray("labels") ?: JSONArray()
        return Grid(
            json.optInt("columns", 3).coerceIn(MIN, MAX),
            json.optInt("rows", 2).coerceIn(MIN, MAX),
            (0 until list.length()).map { list.optString(it) },
        )
    }

    fun save(context: Context, grid: Grid) {
        val json = JSONObject()
            .put("columns", grid.columns)
            .put("rows", grid.rows)
            .put("labels", JSONArray(grid.labels))
        Variant.prefs(context).edit().putString(PREF, json.toString()).apply()
    }
}
