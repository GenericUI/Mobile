@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.apple.AppleDatabaseNativeImpl
import com.nexustools.genericui.apple.ApplePreferenceStoreNativeImpl
import com.nexustools.genericui.apple.AppleResourceResolverNativeImpl
import com.nexustools.genericui.apple.AppleUserDirectoryNativeImpl
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.enums.system.BackendTarget
import com.nexustools.genericui.enums.system.PermissionStatus
import com.nexustools.genericui.enums.system.PermissionType
import com.nexustools.genericui.res.Resources
import com.nexustools.genericui.resources.ResourceID
import com.nexustools.genericui.resources.ResourceType
import com.nexustools.genericui.util.CacheDirectory
import com.nexustools.genericui.util.ConfigDirectory
import com.nexustools.genericui.util.db.DatabaseColumnSpec
import com.nexustools.genericui.util.db.DatabaseColumnType
import com.nexustools.genericui.util.db.DatabaseFilter
import com.nexustools.genericui.util.db.DatabaseQuery
import com.nexustools.genericui.util.db.DatabaseRecord
import com.nexustools.genericui.util.db.DatabaseSortDirection
import com.nexustools.genericui.util.db.DatabaseTableSchema
import com.nexustools.knode.buffer.KNodeBuffer
import com.nexustools.knode.buffer.KNodeBufferEncoding
import com.nexustools.knode.io.KNodeReadable
import com.nexustools.knode.io.KNodeWritable
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite

@JestSuite
val iosAsyncIoDatabaseAndNetworkingSuite: JestSuiteNode = jestSuite("IosAsyncIoDatabaseAndNetworkingTest") {

    it("testIosUserDirectoryPreferencesAndResourceStream") {

        val factory = IosNativeFactory()
        expect(factory.backendTarget).toEqual(BackendTarget.IOS)
        expect(factory.backendName).toEqual("ios")
        expect(factory.supportsSystemTray).toBe(false)

        val tray = factory.createSystemTray()
        expect(tray is IosSystemTrayImpl).toBe(true)
        expect(tray.isSupported).toBe(false)
        var caughtFailure1: Throwable? = null
        try {
            tray.setIcon("icon.png")
        } catch (t: Throwable) {
            caughtFailure1 = t
        }
        expect(caughtFailure1 is UnsupportedOperationException).toBe(true)
        var caughtFailure2: Throwable? = null
        try {
            tray.setTooltip("tip")
        } catch (t: Throwable) {
            caughtFailure2 = t
        }
        expect(caughtFailure2 is UnsupportedOperationException).toBe(true)
        var caughtFailure3: Throwable? = null
        try {
            tray.setBadgeText("1")
        } catch (t: Throwable) {
            caughtFailure3 = t
        }
        expect(caughtFailure3 is UnsupportedOperationException).toBe(true)
        var caughtFailure4: Throwable? = null
        try {
            tray.setContextMenu(null)
        } catch (t: Throwable) {
            caughtFailure4 = t
        }
        expect(caughtFailure4 is UnsupportedOperationException).toBe(true)
        var caughtFailure5: Throwable? = null
        try {
            tray.setOnTrayIconClicked {}
        } catch (t: Throwable) {
            caughtFailure5 = t
        }
        expect(caughtFailure5 is UnsupportedOperationException).toBe(true)

        val perms = factory.createPermissionManager()
        expect(perms is IosPermissionManagerImpl).toBe(true)
        expect(perms.checkPermission(PermissionType.SYSTEM_TRAY)).toEqual(PermissionStatus.NOT_APPLICABLE)

        val prevFactory = GenericUI.activeFactory
        try {
            GenericUI.activeFactory = factory

            val configDirImpl = factory.createConfigDirectory("IosTestSuiteApp", "ui")
            val cacheDirImpl = factory.createCacheDirectory("IosTestSuiteApp", "thumbnails")
            expect(configDirImpl is AppleUserDirectoryNativeImpl).toBe(true)
            expect(cacheDirImpl is AppleUserDirectoryNativeImpl).toBe(true)
            expect(configDirImpl.usesFileSystemBasePath).toBe(true)
            expect(cacheDirImpl.usesFileSystemBasePath).toBe(true)

            val configDir = ConfigDirectory(appName = "IosTestSuiteApp", subdirectory = "ui", factory = factory)
            val cacheDir = CacheDirectory(appName = "IosTestSuiteApp", subdirectory = "thumbnails", factory = factory)
            expect(configDir.write("layout.json", KNodeBuffer.from("{\"dock\":true}"))).toBe(true)
            expect(configDir.readTextAsync("layout.json")).toEqual("{\"dock\":true}")

            val prefs = factory.createPreferenceStore("IosTestSuiteApp")
            expect(prefs is ApplePreferenceStoreNativeImpl).toBe(true)
            prefs.dispose()

            val rawResId = ResourceID(0x7f070222, ResourceType.RAW, "ios_config", "raw/ios_config.json")
            Resources.activeTable.registerRawText(rawResId, "{\"bundle\":\"NSBundle.mainBundle\"}")
            val resolver = factory.createResourceResolver()
            expect(resolver is AppleResourceResolverNativeImpl).toBe(true)
            val resStream = Resources.openStream(rawResId)
            expect(resStream).toBeNotNull(); if (resStream == null) throw AssertionError("Expected resStream to be non-null")
            expect(resStream is KNodeReadable).toBe(true)
            expect(resStream.readAll().await().toString(KNodeBufferEncoding.UTF8)).toEqual("{\"bundle\":\"NSBundle.mainBundle\"}")
            resStream.close().await()

            configDir.clear()
            cacheDir.clear()
            configDir.dispose()
            cacheDir.dispose()
        } finally {
            GenericUI.activeFactory = prevFactory
        }

    }


    it("testIosDatabaseSqlite3AndStreams") {

        val factory = IosNativeFactory()
        val db = factory.createDatabase("IosCatalog", ":memory:", 2)
        expect(db is AppleDatabaseNativeImpl).toBe(true)

        val schema = DatabaseTableSchema(
            tableName = "widgets",
            primaryKeyColumn = "key",
            columns = listOf(
                DatabaseColumnSpec("key", DatabaseColumnType.STRING, primaryKey = true),
                DatabaseColumnSpec("name", DatabaseColumnType.STRING, nullable = false, indexed = true),
                DatabaseColumnSpec("priority", DatabaseColumnType.INT64, nullable = false, indexed = true)
            )
        )
        expect(db.defineTable(schema)).toBe(true)
        expect(db.putRecord(
                "widgets",
                DatabaseRecord("w1").withString("name", "UINavigationBar").withLong("priority", 10L)
            )).toBe(true)
        expect(db.putRecord(
                "widgets",
                DatabaseRecord("w2").withString("name", "UITableView").withLong("priority", 20L)
            )).toBe(true)

        val query = DatabaseQuery.from("widgets")
            .where(DatabaseFilter.gte("priority", 10L))
            .orderBy("priority", DatabaseSortDirection.DESCENDING)
        val rows = db.query(query)
        expect(rows.size).toEqual(2)
        expect(rows.first().key).toEqual("w2")

        val writable: KNodeWritable = db.openWritable("blobs", "icon")
        writable.write(byteArrayOf(9, 8, 7))
        writable.end().await()

        val readable: KNodeReadable? = db.openReadable("blobs", "icon")
        expect(readable).toBeNotNull(); if (readable == null) throw AssertionError("Expected readable to be non-null")
        expect(readable.readAll().await().toByteArray().toList()).toEqual(listOf<Byte>(9, 8, 7))
        readable.close().await()
        db.dispose()

    }
}
