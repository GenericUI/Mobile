package com.nexustools.genericui.android

import android.content.Context
import com.nexustools.genericui.component.system.PreferenceChangeListener
import com.nexustools.knode.codecs.BinaryValue
import com.nexustools.knode.codecs.BinaryValueKind
import com.nexustools.knode.codecs.BinaryObjectCodec
import com.nexustools.knode.codecs.BinarySerializableObject
import com.nexustools.genericui.component.system.PreferenceStore
import com.nexustools.knode.codecs.BinaryJson
import org.robolectric.RuntimeEnvironment
import java.io.File
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite
import com.nexustools.knode.jest.dsl.expect

private data class ProfileSettings(
    val profileName: String,
    val fontSize: Int,
    val refreshMs: Long,
    val zoomRatio: Double,
    val darkMode: Boolean,
    val pinnedTabs: List<String>
)
private data class SerializableBundle(
    val label: String,
    val order: List<String>
) : BinarySerializableObject {
    override fun toBinaryMap(): Map<String, Any?> = linkedMapOf(
        "label" to label,
        "order" to order
    )

    override fun fromBinaryFields(fields: Map<String, BinaryValue>): Any = SerializableBundle(
        label = fields["label"]?.asString() ?: label,
        order = fields["order"]?.arrayElements?.mapNotNull { it.asString() } ?: order
    )
}

private class AndroidPreferenceStoreMigrationTestProvider : java.util.function.Supplier<Any> {
    override fun get(): Any = jestSuite("AndroidPreferenceStoreMigrationTest") {
    lateinit var context: Context

    beforeEach {

        AndroidPreferenceStoreImpl.applicationContext = null
        AndroidViewHandle.activeContext = null
        context = RuntimeEnvironment.getApplication()

    }

    afterEach {

        AndroidPreferenceStoreImpl.applicationContext = null
        AndroidViewHandle.activeContext = null

    }


    it("writesDirectlyToAndroidSharedPreferencesWithoutCreatingBsonFiles") {

        val appName = "DirectPrefsApp_${System.nanoTime()}"
        val cleanName = AndroidPreferenceStoreImpl.sanitizePrefsName(appName)
        val impl = AndroidPreferenceStoreImpl(appName = appName, context = context)

        expect(impl.storageLocationDescription).toEqual("SharedPreferences($cleanName)")
        expect(impl.usesNativeChangeListener).toBe(true)

        impl.writeValue("enabled", BinaryValue.ofBoolean(true))
        impl.writeValue("retries", BinaryValue.ofInt(5))
        impl.writeValue("timestamp", BinaryValue.ofLong(1_700_000_000_123L))
        impl.writeValue("scale", BinaryValue.ofFloat(1.25f))
        impl.writeValue("pi", BinaryValue.ofDouble(3.141592653589793))
        impl.writeValue("host", BinaryValue.ofString("99.250.105.120"))
        expect(impl.flush()).toBe(true)

        val nativePrefs = context.getSharedPreferences(cleanName, Context.MODE_PRIVATE)
        expect(nativePrefs.getBoolean("enabled", false)).toEqual(true)
        expect(nativePrefs.getInt("retries", -1)).toEqual(5)
        expect(nativePrefs.getLong("timestamp", -1L)).toEqual(1_700_000_000_123L)
        expect(nativePrefs.getFloat("scale", -1f)).toEqual(1.25f)
        expect(nativePrefs.getString("pi", null)).toEqual("3.141592653589793")
        expect(nativePrefs.getString("host", null)).toEqual("99.250.105.120")

        val legacyDir = File(context.filesDir, "genericui-prefs/$cleanName")
        expect(legacyDir.exists()).toBe(false)

        impl.dispose()

    }


    it("roundTripsPrimitivesAmbiguousStringsSetsOrderedListsAndStructuredObjects") {

        val appName = "RoundTripPrefsApp_${System.nanoTime()}"
        val cleanName = AndroidPreferenceStoreImpl.sanitizePrefsName(appName)
        val factory = AndroidNativeFactory(context)
        val store = PreferenceStore(appName = appName, factory = factory)

        val profile = ProfileSettings(
            profileName = "studio-main",
            fontSize = 15,
            refreshMs = 60_000L,
            zoomRatio = 1.875,
            darkMode = true,
            pinnedTabs = listOf("timeline", "assets", "inspector", "timeline")
        )
        val customSerializable = SerializableBundle(
            label = "workspace",
            order = listOf("third", "first", "second")
        )
        val structuredMap = linkedMapOf<String, Any?>(
            "endpoint" to "99.250.105.120",
            "port" to 8443,
            "tls" to true,
            "ratio" to 2.5,
            "routes" to listOf("/health", "/metrics", "/api/v1")
        )
        val orderedList = listOf("zeta", "alpha", "mu", "alpha")
        val stringSet = linkedSetOf("alpha", "beta", "gamma")

        store.edit {
            putBoolean("bool_true", true)
            putBoolean("bool_false", false)
            put("byte_val", 7.toByte())
            put("short_val", 312.toShort())
            putInt("int_val", -98765)
            putLong("long_val", 9_000_000_001L)
            putFloat("float_val", 2.375f)
            putDouble("double_val", 10.0)
            putDouble("double_precise", 3.141592653589793)
            putString("str_decimal", "10.0")
            putString("str_json_like", "{\"not\":\"json\"}")
            putString("str_ip", "99.250.105.120")
            putString("str_empty", "")
            putStringSet("string_set", stringSet)
            putStringList("ordered_list", orderedList)
            put("map_val", structuredMap)
            put("profile_obj", profile)
            put("serializable_obj", customSerializable)
        }

        // Seed pre-existing raw SharedPreferences keys directly without GenericUI metadata
        val nativePrefs = context.getSharedPreferences(cleanName, Context.MODE_PRIVATE)
        expect(nativePrefs.edit()
                .putBoolean("raw_bool", true)
                .putInt("raw_int", 42)
                .putLong("raw_long", 8_000_000_007L)
                .putFloat("raw_float", 4.5f)
                .putStringSet("raw_set", setOf("red", "blue"))
                .putString("raw_plain_str", "99.250.105.120")
                .putString("raw_decimal_str", "10.0")
                .putString("raw_json_obj", "{\"k\":123,\"ok\":true}")
                .putString("raw_json_arr", "[\"first\",\"second\"]")
                .commit()).toBe(true)
        store.dispose()

        // Reopen with a brand-new instance to ensure full SharedPreferences persistence
        val reopened = PreferenceStore(appName = appName, factory = factory)
        expect(reopened.getBoolean("bool_true")).toEqual(true)
        expect(reopened.getBoolean("bool_false", defaultValue = true)).toEqual(false)
        expect(reopened.get<Byte>("byte_val")).toEqual(7.toByte())
        expect(reopened.get<Short>("short_val")).toEqual(312.toShort())
        expect(reopened.getInt("int_val")).toEqual(-98765)
        expect(reopened.getLong("long_val")).toEqual(9_000_000_001L)
        expect(reopened.getFloat("float_val")).toEqual(2.375f)

        val doubleElem = reopened.getValue("double_val")
        expect(doubleElem).toBeNotNull(); if (doubleElem == null) throw AssertionError("Expected doubleElem to be non-null")
        expect(doubleElem.kind).toEqual(BinaryValueKind.FLOAT64)
        expect(doubleElem.isFloatingPoint).toBe(true)
        expect(reopened.getDouble("double_val")).toEqual(10.0)
        expect(reopened.getDouble("double_precise")).toEqual(3.141592653589793)

        val decimalStrElem = reopened.getValue("str_decimal")
        expect(decimalStrElem).toBeNotNull(); if (decimalStrElem == null) throw AssertionError("Expected decimalStrElem to be non-null")
        expect(decimalStrElem.kind).toEqual(BinaryValueKind.STRING)
        expect(reopened.getString("str_decimal")).toEqual("10.0")
        expect(reopened.get<Any>("str_decimal")).toEqual("10.0")

        val jsonLikeStrElem = reopened.getValue("str_json_like")
        expect(jsonLikeStrElem).toBeNotNull(); if (jsonLikeStrElem == null) throw AssertionError("Expected jsonLikeStrElem to be non-null")
        expect(jsonLikeStrElem.kind).toEqual(BinaryValueKind.STRING)
        expect(reopened.getString("str_json_like")).toEqual("{\"not\":\"json\"}")
        expect(reopened.get<Any>("str_json_like")).toEqual("{\"not\":\"json\"}")

        expect(reopened.getString("str_ip")).toEqual("99.250.105.120")
        expect(reopened.contains("str_empty")).toBe(true)
        expect(reopened.getString("str_empty")).toEqual("")

        expect(reopened.getStringSet("string_set")).toEqual(stringSet)
        expect(reopened.getStringList("ordered_list")).toEqual(orderedList)

        val loadedMap = reopened.get<Map<String, Any?>>("map_val")
        expect(loadedMap).toBeNotNull(); if (loadedMap == null) throw AssertionError("Expected loadedMap to be non-null")
        expect(loadedMap["endpoint"]).toEqual("99.250.105.120")
        expect(loadedMap["port"]).toEqual(8443)
        expect(loadedMap["tls"]).toEqual(true)
        expect(loadedMap["ratio"]).toEqual(2.5)
        expect(loadedMap["routes"]).toEqual(listOf("/health", "/metrics", "/api/v1"))

        val loadedProfile = reopened.get<ProfileSettings>("profile_obj")
        expect(loadedProfile).toEqual(profile)

        val loadedSerializable = reopened.getOrDefault(
            "serializable_obj",
            SerializableBundle(label = "fallback", order = emptyList())
        )
        expect(loadedSerializable).toEqual(customSerializable)

        // Verify raw SharedPreferences compatibility
        expect(reopened.getBoolean("raw_bool")).toEqual(true)
        expect(reopened.getInt("raw_int")).toEqual(42)
        expect(reopened.getLong("raw_long")).toEqual(8_000_000_007L)
        expect(reopened.getFloat("raw_float")).toEqual(4.5f)
        expect(reopened.getStringSet("raw_set")).toEqual(setOf("red", "blue"))
        expect(reopened.getString("raw_plain_str")).toEqual("99.250.105.120")
        expect(reopened.getString("raw_decimal_str")).toEqual("10.0")
        val rawParsedMap = reopened.get<Map<String, Any?>>("raw_json_obj")
        expect(rawParsedMap?.get("k")).toEqual(123)
        expect(rawParsedMap?.get("ok")).toEqual(true)
        expect(reopened.getStringList("raw_json_arr")).toEqual(listOf("first", "second"))

        reopened.dispose()

    }


    it("buffersInMemoryBeforeContextAndFlushesToSharedPreferencesWhenContextAttaches") {

        val appName = "DelayPrefApp_${System.nanoTime()}"
        val cleanName = AndroidPreferenceStoreImpl.sanitizePrefsName(appName)

        // Seed existing SharedPreferences entry before store construction
        val nativePrefs = context.getSharedPreferences(cleanName, Context.MODE_PRIVATE)
        expect(nativePrefs.edit()
                .putString("already_saved", "persisted-value")
                .putString("override_key", "stale-value")
                .commit()).toBe(true)

        // Construct store BEFORE applicationContext or activeContext is set
        val store = AndroidPreferenceStoreImpl(appName = appName)
        store.writeValue("buffered_str", BinaryValue.ofString("queued-val"))
        store.writeValue("buffered_decimal_str", BinaryValue.ofString("10.0"))
        store.writeValue("buffered_double", BinaryValue.ofDouble(4.25))
        store.writeValue("override_key", BinaryValue.ofString("fresh-buffered"))
        store.writeValue(
            "buffered_obj",
            BinaryObjectCodec.toValue(mapOf("items" to listOf("one", "two")))
        )

        expect(store.contains("buffered_str")).toBe(true)
        expect(store.readValue("buffered_str")?.asString()).toEqual("queued-val")
        expect(store.keys()).toEqual(setOf("buffered_decimal_str", "buffered_double", "buffered_obj", "buffered_str", "override_key"))
        expect(nativePrefs.contains("buffered_str")).toBe(false)

        // Attach applicationContext dynamically after writes were buffered
        AndroidPreferenceStoreImpl.applicationContext = context

        expect(store.readValue("already_saved")?.asString()).toEqual("persisted-value")
        expect(store.readValue("override_key")?.asString()).toEqual("fresh-buffered")
        expect(store.readValue("buffered_str")?.asString()).toEqual("queued-val")
        expect(store.readValue("buffered_decimal_str")?.kind).toEqual(BinaryValueKind.STRING)
        expect(store.readValue("buffered_decimal_str")?.asString()).toEqual("10.0")
        expect(store.readValue("buffered_double")?.asDouble()).toEqual(4.25)
        expect(store.flush()).toBe(true)

        // Verify a reopened instance sees both preserved SharedPreferences keys and flushed buffered keys
        val reopened = AndroidPreferenceStoreImpl(appName = appName, context = context)
        expect(reopened.readValue("already_saved")?.asString()).toEqual("persisted-value")
        expect(reopened.readValue("override_key")?.asString()).toEqual("fresh-buffered")
        expect(reopened.readValue("buffered_str")?.asString()).toEqual("queued-val")
        expect(reopened.readValue("buffered_decimal_str")?.asString()).toEqual("10.0")
        expect(reopened.readValue("buffered_double")?.asDouble()).toEqual(4.25)
        expect(reopened.readValue("buffered_obj")?.get("items")?.arrayElements?.mapNotNull { it.asString() }).toEqual(listOf("one", "two"))

        store.dispose()
        reopened.dispose()

    }


    it("migratesLegacyBsonAndBackupFilesOnceIntoSharedPreferencesAndDeletesLegacyFiles") {

        val appName = "LegacyBsonApp_${System.nanoTime()}"
        val cleanName = AndroidPreferenceStoreImpl.sanitizePrefsName(appName)

        val sharedPrefs = context.getSharedPreferences(cleanName, Context.MODE_PRIVATE)
        expect(sharedPrefs.edit().putString("alreadyPresent", "modern-shared-val").commit()).toBe(true)

        val legacyDir = File(context.filesDir, "genericui-prefs/$cleanName").apply { mkdirs() }
        File(legacyDir, "migrated_str.bson").writeBytes(
            BinaryJson.encodeValue(BinaryValue.ofString("10.0"))
        )
        File(legacyDir, "migrated_double.bson").writeBytes(
            BinaryJson.encodeValue(BinaryValue.ofDouble(12.75))
        )
        File(legacyDir, "migrated_list.bson").writeBytes(
            BinaryJson.encodeValue(
                BinaryValue.ofArray(
                    listOf(BinaryValue.ofString("second"), BinaryValue.ofString("first"))
                )
            )
        )
        // Corrupt primary .bson should fall back to valid .bson.old
        File(legacyDir, "recovered_backup.bson").writeBytes(byteArrayOf(0x09, 0x7F, 0x00))
        File(legacyDir, "recovered_backup.bson.old").writeBytes(
            BinaryJson.encodeValue(BinaryValue.ofString("recovered-old-val"))
        )
        File(legacyDir, "backup_only.bson.old").writeBytes(
            BinaryJson.encodeValue(BinaryValue.ofLong(9_000_000_001L))
        )
        // Existing SharedPreferences key must NOT be overwritten by stale .bson
        File(legacyDir, "alreadyPresent.bson").writeBytes(
            BinaryJson.encodeValue(BinaryValue.ofString("stale-bson-val"))
        )
        File(legacyDir, ".sharedprefs-migrated").writeText("1")

        val store = AndroidPreferenceStoreImpl(appName = appName, context = context)

        expect(store.readValue("alreadyPresent")?.asString()).toEqual("modern-shared-val")
        expect(store.readValue("migrated_str")?.kind).toEqual(BinaryValueKind.STRING)
        expect(store.readValue("migrated_str")?.asString()).toEqual("10.0")
        expect(store.readValue("migrated_double")?.kind).toEqual(BinaryValueKind.FLOAT64)
        expect(store.readValue("migrated_double")?.asDouble()).toEqual(12.75)
        expect(store.readValue("migrated_list")?.arrayElements?.mapNotNull { it.asString() }).toEqual(listOf("second", "first"))
        expect(store.readValue("recovered_backup")?.asString()).toEqual("recovered-old-val")
        expect(store.readValue("backup_only")?.asLong()).toEqual(9_000_000_001L)

        expect(legacyDir.exists()).toBe(false)

        // Delete a migrated key and verify a newly opened store keeps it deleted
        store.remove("migrated_str")
        expect(store.contains("migrated_str")).toBe(false)
        expect(store.readValue("migrated_str")).toBeNull()

        val secondStore = AndroidPreferenceStoreImpl(appName = appName, context = context)
        expect(secondStore.readValue("migrated_str")).toBeNull()
        expect(secondStore.readValue("recovered_backup")?.asString()).toEqual("recovered-old-val")

        store.dispose()
        secondStore.dispose()

    }


    it("removeClearKeysContainsFlushAndChangeListenersWorkCleanly") {

        val appName = "ListenerPrefsApp_${System.nanoTime()}"
        val cleanName = AndroidPreferenceStoreImpl.sanitizePrefsName(appName)
        val store = AndroidPreferenceStoreImpl(appName = appName, context = context)

        val events = mutableListOf<Triple<String, String?, Any?>>()
        val listener = PreferenceChangeListener { storeName, key, newValue ->
            events.add(Triple(storeName, key, newValue))
        }
        store.addChangeListener(listener)

        store.writeValue("alpha", BinaryValue.ofString("one"))
        store.writeValue("beta", BinaryValue.ofInt(2))
        store.writeValue("gamma", BinaryValue.ofString("{\"not\":\"json\"}"))

        expect(events.size).toEqual(3)
        expect(events[0]).toEqual(Triple(appName, "alpha", "one"))
        expect(events[1]).toEqual(Triple(appName, "beta", 2))
        expect(events[2]).toEqual(Triple(appName, "gamma", "{\"not\":\"json\"}"))
        expect(store.keys()).toEqual(setOf("alpha", "beta", "gamma"))
        expect(store.contains("beta")).toBe(true)

        // External SharedPreferences write must notify via OnSharedPreferenceChangeListener
        val nativePrefs = context.getSharedPreferences(cleanName, Context.MODE_PRIVATE)
        expect(nativePrefs.edit().putInt("external_key", 99).commit()).toBe(true)
        expect(events.size).toEqual(4)
        expect(events[3]).toEqual(Triple(appName, "external_key", 99))
        expect(store.contains("external_key")).toBe(true)

        // Writing BinaryValue.Null removes key and notifies null once
        store.writeValue("alpha", BinaryValue.Null)
        expect(store.contains("alpha")).toBe(false)
        expect(events.size).toEqual(5)
        expect(events[4]).toEqual(Triple(appName, "alpha", null))

        // Removing key notifies once
        store.remove("beta")
        expect(store.contains("beta")).toBe(false)
        expect(events.size).toEqual(6)
        expect(events[5]).toEqual(Triple(appName, "beta", null))

        expect(store.flush()).toBe(true)

        // Clearing removes all entries in both prefs and metadata prefs and notifies (appName, null, null) once
        store.clear()
        expect(store.keys().isEmpty()).toBe(true)
        expect(nativePrefs.all.isEmpty()).toBe(true)
        val metaPrefs = context.getSharedPreferences("${cleanName}_genericui_kinds", Context.MODE_PRIVATE)
        expect(metaPrefs.all.isEmpty()).toBe(true)
        expect(events.size).toEqual(7)
        expect(events[6]).toEqual(Triple(appName, null, null))

        store.removeChangeListener(listener)
        store.dispose()
        expect(store.isDisposed).toBe(true)
        expect(store.flush()).toBe(false)

        // Disposed store must no longer dispatch listener events on external changes
        expect(nativePrefs.edit().putString("after_dispose", "ignored").commit()).toBe(true)
        expect(events.size).toEqual(7)

    }
    }
}

@JestSuite
val androidPreferenceStoreMigrationSuite: JestSuiteNode = MobileRobolectricJestSandbox.suite(
    name = "AndroidPreferenceStoreMigrationTest",
    providerClassName = AndroidPreferenceStoreMigrationTestProvider::class.java.name,
    sdk = 35
)
