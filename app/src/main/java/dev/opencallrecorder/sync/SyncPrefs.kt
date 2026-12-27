package dev.opencallrecorder.sync

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import dev.opencallrecorder.data.Person
import java.security.KeyStore
import java.time.DayOfWeek
import java.time.LocalTime
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class CloudKind { DRIVE, WEBDAV }

/** The connected cloud and how the last sync went. */
data class SyncStatus(val kind: CloudKind?, val account: String, val lastRun: Long, val problem: CloudProblem?, val failures: Int)

object SyncPrefs {
    private lateinit var prefs: SharedPreferences
    private val _plan = MutableStateFlow(SyncPlan())
    private val _status = MutableStateFlow(SyncStatus(null, "", 0, null, 0))
    val plan: StateFlow<SyncPlan> = _plan
    val status: StateFlow<SyncStatus> = _status

    fun init(context: Context) {
        prefs = context.getSharedPreferences("sync", Context.MODE_PRIVATE)
        val base = SyncPlan()
        _plan.value = SyncPlan(
            whenTo = pick("when", base.whenTo),
            hours = prefs.getInt("hours", base.hours),
            time = LocalTime.ofSecondOfDay(prefs.getInt("time", base.time.toSecondOfDay()).toLong()),
            days = prefs.getStringSet("days", null)?.map(DayOfWeek::valueOf)?.toSet() ?: base.days,
            wifiOnly = prefs.getBoolean("wifi", base.wifiOnly),
            chargingOnly = prefs.getBoolean("charging", base.chargingOnly),
            batteryOk = prefs.getBoolean("battery", base.batteryOk),
            calls = pick("calls", base.calls),
            onlyPeople = prefs.getBoolean("only_people", base.onlyPeople),
            people = prefs.getString("people", null)?.let(Person::fromJson).orEmpty(),
            minSeconds = prefs.getInt("min_seconds", base.minSeconds),
            since = prefs.getLong("since", base.since),
        )
        _status.value = SyncStatus(
            CloudKind.entries.firstOrNull { it.name == prefs.getString("kind", null) },
            prefs.getString("account", null).orEmpty(),
            prefs.getLong("last_run", 0),
            CloudProblem.entries.firstOrNull { it.name == prefs.getString("problem", null) },
            prefs.getInt("failures", 0),
        )
    }

    private inline fun <reified T : Enum<T>> pick(key: String, base: T): T =
        enumValues<T>().firstOrNull { it.name == prefs.getString(key, null) } ?: base

    fun setPlan(value: SyncPlan) {
        _plan.value = value
        prefs.edit {
            putString("when", value.whenTo.name)
            putInt("hours", value.hours)
            putInt("time", value.time.toSecondOfDay())
            putStringSet("days", value.days.map { it.name }.toSet())
            putBoolean("wifi", value.wifiOnly)
            putBoolean("charging", value.chargingOnly)
            putBoolean("battery", value.batteryOk)
            putString("calls", value.calls.name)
            putBoolean("only_people", value.onlyPeople)
            putString("people", Person.toJson(value.people))
            putInt("min_seconds", value.minSeconds)
            putLong("since", value.since)
        }
    }

    fun setStatus(value: SyncStatus) {
        _status.value = value
        prefs.edit {
            putString("kind", value.kind?.name)
            putString("account", value.account)
            putLong("last_run", value.lastRun)
            putString("problem", value.problem?.name)
            putInt("failures", value.failures)
        }
    }

    data class Login(val address: String, val user: String, val password: String)

    /** The password is encrypted with a key that never leaves this phone's secure storage. */
    var webDav: Login?
        get() = runCatching {
            Login(prefs.getString("dav_address", null)!!, prefs.getString("dav_user", null)!!, Vault.open(prefs.getString("dav_secret", null)!!))
        }.getOrNull()
        set(value) = prefs.edit {
            putString("dav_address", value?.address)
            putString("dav_user", value?.user)
            putString("dav_secret", value?.password?.let(Vault::seal))
        }
}

private object Vault {
    private const val KEY = "sync"
    private const val IV = 12

    fun seal(text: String): String {
        val cipher = cipher().apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Base64.encodeToString(cipher.iv + cipher.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }

    fun open(sealed: String): String {
        val all = Base64.decode(sealed, Base64.NO_WRAP)
        val cipher = cipher().apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, all, 0, IV)) }
        return String(cipher.doFinal(all, IV, all.size - IV))
    }

    private fun cipher() = Cipher.getInstance("AES/GCM/NoPadding")

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec) }.generateKey()
    }
}
