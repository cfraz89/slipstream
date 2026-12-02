package io.github.cfraz89.slipstream

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.util.Log
import io.github.cfraz89.slipstream.ui.R
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** What a profile's shown with. */
enum class ProfileIcon(val res: Int, val title: String) {
    SCREEN(R.drawable.ic_sl_screen, "Screen"),
    CAR(R.drawable.ic_sl_car, "Car"),
    BIKE(R.drawable.ic_sl_bike, "Bike"),
}

/** A set of settings, under a name. */
data class Profile(val id: String, val name: String, val icon: ProfileIcon = ProfileIcon.SCREEN)

/** A head unit in the profile it uses, by address; its name as last seen, for showing. */
data class ProfileDevice(val address: String, val name: String, val profile: String)

/** A screen editing one profile's settings, which [Profiles.prefs] reads through it. */
interface ProfileEditor {
    val editingProfile: String?
}

/**
 * The profiles, each with settings of its own. Each head unit belongs to at most one profile, and
 * one without uses the default. Whose settings [Variant.prefs] reads: a [ProfileEditor]'s profile,
 * through it; else the session's, which starts as its head unit's and the phone remote can change;
 * else, with no session, the default's.
 *
 * What isn't a profile's - the session's status, the phone's own Bluetooth address, the custom
 * switchgear mappings, which head unit has which profile - stays in [global]. There's always one
 * profile, from install on.
 */
object Profiles {
    /** On an intent from a [ProfileEditor] to a screen that edits the same profile. */
    const val EXTRA_PROFILE = "io.github.cfraz89.slipstream.PROFILE"

    private const val TAG = "slipstream"
    private const val GLOBAL = Variant.PREFS
    // Named for vehicles, as they first were; kept so settings already stored still read.
    private const val KEY_PROFILES = "vehicles"
    /** Unread; kept in [GLOBAL_KEYS] so installs that stored it don't move it into a profile. */
    private const val KEY_SELECTED = "vehicle"
    private const val KEY_DEVICES = "profile_devices"
    private const val KEY_DEFAULT = "default_profile"
    private const val KEY_MIGRATED = "profile_devices_migrated"
    /** The session's profile, written for screens to watch for changes; [activeId] is what's read. */
    const val KEY_ACTIVE = "active_profile"
    private const val KEY_DISABLED = "disabled_profiles"
    /** Each profile's one device, before head units had profiles: an address, a name, "any" or blank. */
    private const val LEGACY_TARGET = "target"
    private val ADDRESS = Regex("([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}")

    /** Keys in [GLOBAL] that stay there; any other moves to the first profile when profiles arrive. */
    private val GLOBAL_KEYS = setOf(
        KEY_PROFILES, KEY_SELECTED, KEY_DEVICES, KEY_DEFAULT, KEY_MIGRATED, KEY_ACTIVE, KEY_DISABLED, "status", "retryable",
        "linked", "bluetooth_address", "aa_server_found", "crash_reports", "profiles_custom", "listening",
    )

    fun global(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(GLOBAL, Context.MODE_PRIVATE)

    /** The session's profile, by id; null between sessions. */
    @Volatile private var activeId: String? = null

    /** The settings [context] reads: see [Profiles]. */
    fun prefs(context: Context): SharedPreferences = prefsOf(context, currentId(context))

    /** Whose settings [context] reads, cheaply, for every key. */
    fun currentId(context: Context): String = editorOf(context) ?: activeId ?: default(context).id

    /** Whether [id]'s head units are connected to; the default's being any without a profile. */
    fun enabled(context: Context, id: String): Boolean =
        id !in global(context).getStringSet(KEY_DISABLED, emptySet())!!

    fun setEnabled(context: Context, id: String, enabled: Boolean) {
        val disabled = global(context).getStringSet(KEY_DISABLED, emptySet())!!
        global(context).edit().putStringSet(KEY_DISABLED, if (enabled) disabled - id else disabled + id).apply()
    }

    /** Whether [address] may connect: its profile, or the default where it has none, is enabled. */
    fun accepts(context: Context, address: String): Boolean =
        enabled(context, (profileOf(context, address) ?: default(context)).id)

    /** [intent] with [EXTRA_PROFILE] set to the profile [context] is editing, if any. */
    fun editing(context: Context, intent: Intent): Intent =
        editorOf(context)?.let { intent.putExtra(EXTRA_PROFILE, it) } ?: intent

    fun current(context: Context): Profile {
        val id = currentId(context)
        return all(context).firstOrNull { it.id == id } ?: default(context)
    }

    /** The session's profile, or null between sessions. */
    fun active(context: Context): Profile? = activeId?.let { id -> all(context).firstOrNull { it.id == id } }

    /** The profile [context]'s screen is editing, where it's one that does. */
    private fun editorOf(context: Context): String? {
        var c: Context? = context
        while (c != null) {
            if (c is ProfileEditor) return c.editingProfile
            c = (c as? ContextWrapper)?.baseContext
        }
        return null
    }

    /** The session's head unit, by address, and its name. */
    @Volatile private var activeUnit: Pair<String, String>? = null

    /** The session's head unit's name, or null between sessions. */
    fun activeUnitName(): String? = activeUnit?.second

    /**
     * Mid-session, from the phone remote: [id]'s settings from then on, and the head unit's
     * profile for its sessions to come.
     */
    fun activate(context: Context, id: String) {
        if (activeId == null) return
        val unit = activeUnit
        if (unit != null) assign(context, unit.first, unit.second, id) else switchTo(context, id)
    }

    /** Where [address] is the session's head unit, the session onto the profile it now has. */
    private fun follow(context: Context, address: String) {
        if (activeId == null || activeUnit?.first?.equals(address, ignoreCase = true) != true) return
        switchTo(context, profileOf(context, address)?.id ?: default(context).id)
    }

    private fun switchTo(context: Context, id: String) {
        if (id == activeId) return
        activeId = id
        Log.i(TAG, "Profile for ${activeUnit?.second}: ${all(context).firstOrNull { it.id == id }?.name}")
        Mappings.invalidate()
        Session.current?.profileChanged()
        global(context).edit().putString(KEY_ACTIVE, id).apply()
    }

    /** At a session's end. */
    fun disconnected(context: Context) {
        activeId = null
        activeUnit = null
        Mappings.invalidate()
        global(context).edit().remove(KEY_ACTIVE).apply()
    }

    fun prefsOf(context: Context, id: String): SharedPreferences =
        context.applicationContext.getSharedPreferences("${GLOBAL}_vehicle_$id", Context.MODE_PRIVATE)

    /** Every profile, the default named [DEFAULT_NAME] with the screen icon whatever's stored for it. */
    @Synchronized
    fun all(context: Context): List<Profile> {
        val stored = stored(context)
        val defaultId = global(context).getString(KEY_DEFAULT, null)?.takeIf { id -> stored.any { it.id == id } }
            ?: stored.first().id
        return stored.map { if (it.id == defaultId) it.copy(name = DEFAULT_NAME, icon = ProfileIcon.SCREEN) else it }
    }

    const val DEFAULT_NAME = "Default"

    @Synchronized
    private fun stored(context: Context): List<Profile> {
        val json = global(context).getString(KEY_PROFILES, null) ?: return listOf(firstProfile(context))
        return try {
            val array = JSONArray(json)
            (0 until array.length()).map {
                val o = array.getJSONObject(it)
                Profile(
                    o.getString("id"),
                    if (o.isNull("name")) defaultName(it) else o.getString("name"),
                    ProfileIcon.entries.firstOrNull { icon -> icon.name == o.optString("icon") } ?: ProfileIcon.SCREEN,
                )
            }.ifEmpty { listOf(firstProfile(context)) }
        } catch (e: Exception) {
            Log.w(TAG, "Profiles unreadable", e)
            listOf(firstProfile(context))
        }
    }

    /** "Profile 2" for the second, say: what a new one's offered as. */
    fun defaultName(index: Int) = "Profile ${index + 1}"

    /** A new profile with default settings. */
    fun add(context: Context, name: String, icon: ProfileIcon): Profile {
        val stored = stored(context)
        val profile = Profile(UUID.randomUUID().toString(), name.trim().ifEmpty { defaultName(stored.size) }, icon)
        write(context, stored + profile)
        return profile
    }

    /** Not the default's, which keeps its name and icon. */
    fun update(context: Context, id: String, name: String, icon: ProfileIcon) {
        if (id == default(context).id) return
        write(context, stored(context).map { if (it.id == id) it.copy(name = name.trim().ifEmpty { it.name }, icon = icon) else it })
    }

    /** Never the default. Their head units go back to it, and a session on one of them to it. */
    fun remove(context: Context, ids: Set<String>) {
        val gone = ids - default(context).id
        if (gone.isEmpty()) return
        write(context, stored(context).filter { it.id !in gone })
        writeDevices(context, devices(context).filter { it.profile !in gone })
        for (id in gone) prefsOf(context, id).edit().clear().apply()
        if (activeId in gone) activate(context, default(context).id)
    }

    /** The profile for head units without one of their own: the first, until another's chosen. */
    fun default(context: Context): Profile {
        val all = all(context)
        val id = global(context).getString(KEY_DEFAULT, null)
        return all.firstOrNull { it.id == id } ?: all.first()
    }

    /** Head units with a profile of their own: never the default, which has none. */
    @Synchronized
    fun devices(context: Context): List<ProfileDevice> {
        val json = global(context).getString(KEY_DEVICES, null) ?: return emptyList()
        val profiles = all(context).map { it.id }.toSet() - default(context).id
        return try {
            val o = JSONObject(json)
            o.keys().asSequence().map { address ->
                val d = o.getJSONObject(address)
                ProfileDevice(address, d.optString("name").ifEmpty { address }, d.getString("profile"))
            }.filter { it.profile in profiles }.toList()
        } catch (e: Exception) {
            Log.w(TAG, "Head units' profiles unreadable", e)
            emptyList()
        }
    }

    fun devicesOf(context: Context, id: String): List<ProfileDevice> = devices(context).filter { it.profile == id }

    /** The profile [address] belongs to, or null where it has none and uses the default. */
    fun profileOf(context: Context, address: String): Profile? {
        val device = devices(context).firstOrNull { it.address.equals(address, ignoreCase = true) } ?: return null
        return all(context).firstOrNull { it.id == device.profile }
    }

    /** [address] into [id], out of whichever profile it was in; into the default is out of any. */
    fun assign(context: Context, address: String, name: String, id: String) {
        val rest = devices(context).filterNot { it.address.equals(address, ignoreCase = true) }
        writeDevices(context, if (id == default(context).id) rest else rest + ProfileDevice(address.uppercase(), name, id))
        follow(context, address)
    }

    /** [address] out of its profile, to the default. */
    fun unassign(context: Context, address: String) {
        writeDevices(context, devices(context).filterNot { it.address.equals(address, ignoreCase = true) })
        follow(context, address)
    }

    /**
     * As a head unit connects, before the session reads any setting: its profile, or the default
     * where it has none, the session's from then on.
     */
    fun connecting(context: Context, address: String, name: String?): Profile {
        migrate(context)
        val known = profileOf(context, address)
        val profile = known ?: default(context)
        val stored = devices(context).firstOrNull { it.address.equals(address, ignoreCase = true) }?.name
        if (known != null && name != null && name != stored) assign(context, address, name, known.id)
        Log.i(TAG, "${name ?: address} connecting with profile ${profile.name}" + if (known == null) " (the default)" else "")
        activeId = profile.id
        activeUnit = address to (name ?: address)
        Mappings.invalidate()
        global(context).edit().putString(KEY_ACTIVE, profile.id).apply()
        return profile
    }

    /**
     * Each profile's device setting from before head units had profiles, kept where it names a
     * device: a device two profiles named stays with the first, as it did, and an "any" profile
     * becomes the default. Waits for Bluetooth, to look names up among the paired devices.
     */
    fun migrate(context: Context) {
        val global = global(context)
        if (global.getBoolean(KEY_MIGRATED, false)) return
        if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        if (!adapter.isEnabled) return
        val bonded = adapter.bondedDevices
        val devices = devices(context).toMutableList()
        var default: String? = null
        for (profile in all(context)) {
            val prefs = prefsOf(context, profile.id)
            val target = prefs.getString(LEGACY_TARGET, null)?.trim().orEmpty()
            val found: Pair<String, String>? = when {
                target.equals("any", ignoreCase = true) -> {
                    if (default == null) default = profile.id
                    null
                }
                target.isEmpty() || target.equals("auto", ignoreCase = true) -> null
                else ->
                    bonded.firstOrNull { it.address.equals(target, ignoreCase = true) || it.name == target }
                        ?.let { it.address to (it.name ?: it.address) }
                        ?: target.takeIf { ADDRESS.matches(it) }?.let { it to it }
            }
            if (found != null && devices.none { it.address.equals(found.first, ignoreCase = true) }) {
                devices += ProfileDevice(found.first.uppercase(), found.second, profile.id)
                Log.i(TAG, "Profile ${profile.name} has ${found.second}")
            }
            prefs.edit().remove(LEGACY_TARGET).apply()
        }
        writeDevices(context, devices)
        global.edit().apply {
            default?.let { putString(KEY_DEFAULT, it) }
            putBoolean(KEY_MIGRATED, true)
        }.apply()
    }

    private fun write(context: Context, profiles: List<Profile>) {
        val array = JSONArray()
        for (p in profiles) array.put(json(p))
        global(context).edit().putString(KEY_PROFILES, array.toString()).apply()
    }

    @Synchronized
    private fun writeDevices(context: Context, devices: List<ProfileDevice>) {
        val o = JSONObject()
        for (d in devices) o.put(d.address, JSONObject().put("name", d.name).put("profile", d.profile))
        global(context).edit().putString(KEY_DEVICES, o.toString()).commit()
    }

    private fun json(p: Profile) = JSONObject().put("id", p.id).put("name", p.name).put("icon", p.icon.name)

    /** The profile there is before any's added, with the settings from before profiles moved into it. */
    @Synchronized
    private fun firstProfile(context: Context): Profile {
        val global = global(context)
        val profile = Profile(UUID.randomUUID().toString(), defaultName(0))
        val moving = global.all.filterKeys { it !in GLOBAL_KEYS }
        prefsOf(context, profile.id).edit().apply {
            for ((key, value) in moving) {
                when (value) {
                    is String -> putString(key, value)
                    is Boolean -> putBoolean(key, value)
                    is Int -> putInt(key, value)
                    is Long -> putLong(key, value)
                    is Float -> putFloat(key, value)
                    is Set<*> -> putStringSet(key, value.filterIsInstance<String>().toSet())
                }
            }
        }.commit()
        global.edit().apply {
            moving.keys.forEach(::remove)
            putString(KEY_PROFILES, JSONArray().put(json(profile)).toString())
        }.commit()
        return profile
    }
}
