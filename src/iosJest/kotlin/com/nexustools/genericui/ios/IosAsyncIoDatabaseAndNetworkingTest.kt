@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.nexustools.genericui.ios

import com.nexustools.genericui.apple.AppleDatabaseNativeImpl
import com.nexustools.genericui.apple.ApplePreferenceStoreNativeImpl
import com.nexustools.genericui.apple.AppleResourceResolverNativeImpl
import com.nexustools.genericui.apple.AppleUserDirectoryNativeImpl
import com.nexustools.genericui.core.GenericUI
import com.nexustools.genericui.enums.system.BackendTarget
import com.nexustools.genericui.enums.system.PermissionStatus
import com.nexustools.genericui.exception.SystemTrayUnsupportedException
import com.nexustools.genericui.ipados.IpadosNativeFactory
import com.nexustools.genericui.permission.PermissionId
import com.nexustools.genericui.res.Resources
import com.nexustools.genericui.system.ScreenWakeLockManager
import com.nexustools.genericui.system.SystemClipboard
import com.nexustools.genericui.system.WakeLockKind
import kotlinx.coroutines.withTimeout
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
        expect(tray.isDisposed).toBe(false)
        val trayCalls = listOf<() -> Unit>(
            { tray.setIcon("icon.png") },
            { tray.setMacosIcon("icon.png") },
            { tray.setTooltip("tip") },
            { tray.setBadgeText("1") },
            { tray.setContextMenu(null) },
            { tray.setOnTrayIconClicked {} }
        )
        for (call in trayCalls) {
            var caught: Throwable? = null
            try {
                call()
            } catch (t: Throwable) {
                caught = t
            }
            expect(caught is SystemTrayUnsupportedException).toBe(true)
            expect((caught as? SystemTrayUnsupportedException)?.backendName).toEqual("iOS")
        }
        tray.dispose()
        expect(tray.isDisposed).toBe(true)

        val perms = factory.createPermissionManager()
        expect(perms is IosPermissionManagerImpl).toBe(true)
        expect(perms.checkPermission(PermissionId.SYSTEM_TRAY)).toEqual(PermissionStatus.NOT_APPLICABLE)
        expect(perms.checkPermission(PermissionId("custom.ios.perm"))).toEqual(PermissionStatus.NOT_APPLICABLE)

        expect(factory.supportsScreenWakeLock).toBe(true)
        expect(factory.supportsClipboardService).toBe(true)
        val ipadFactory = IpadosNativeFactory()
        expect(ipadFactory.supportsScreenWakeLock).toBe(true)
        expect(ipadFactory.supportsClipboardService).toBe(true)

        val prevFactory = GenericUI.activeFactory
        try {
            GenericUI.activeFactory = factory

            withTimeout(5_000L) {
                val wakeHandle = ScreenWakeLockManager.acquire("IosVideoPlayback", WakeLockKind.SCREEN_BRIGHT)
                expect(ScreenWakeLockManager.activeLockCount).toEqual(1)
                wakeHandle.dispose()
                expect(ScreenWakeLockManager.activeLockCount).toEqual(0)

                SystemClipboard.setText("genericui-ios-clip")
                expect(SystemClipboard.hasText()).toBe(true)
                expect(SystemClipboard.getText()).toEqual("genericui-ios-clip")
                expect(SystemClipboard.getTextAsync()).toEqual("genericui-ios-clip")
                SystemClipboard.clear()
                expect(SystemClipboard.hasText()).toBe(false)
                SystemClipboard.resetForTests()
            }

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
            Resources.activeTable.registerString(rawResId, "{\"bundle\":\"NSBundle.mainBundle\"}")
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
