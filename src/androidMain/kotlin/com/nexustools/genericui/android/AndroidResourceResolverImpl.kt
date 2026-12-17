package com.nexustools.genericui.android

import android.content.Context
import android.os.Looper
import com.nexustools.genericui.jvm.JvmResourceResolverBase
import com.nexustools.genericui.resources.ResourceID
import com.nexustools.genericui.style.color.RgbaColor
import com.nexustools.knode.io.KNodeReadable

/**
 * Android implementation of [com.nexustools.genericui.resources.ResourceResolverNativeImpl] extending
 * [JvmResourceResolverBase] to check Android `AssetManager` and `Context.resources` (`getIdentifier`)
 * first before falling back to JVM classpath/local resources and [DefaultResourceResolverNativeImpl].
 */
internal class AndroidResourceResolverImpl(
    private val context: Context? = null
) : JvmResourceResolverBase(
    customClassLoader = try {
        (context ?: AndroidViewHandle.activeContext ?: AndroidPreferenceStoreImpl.applicationContext)?.classLoader
    } catch (_: Throwable) {
        null
    },
    isOnMainThread = {
        try {
            val mainLooper = Looper.getMainLooper()
            mainLooper != null && Thread.currentThread() === mainLooper.thread
        } catch (_: Throwable) {
            false
        }
    }
) {
    private fun activeContext(): Context? =
        context ?: AndroidViewHandle.activeContext ?: AndroidPreferenceStoreImpl.applicationContext

    private fun lookupAndroidResId(ctx: Context, resId: ResourceID): Int = try {
        val pkg = ctx.packageName
        if (pkg == null) {
            0
        } else {
            val defType = resId.type.directoryName
            val candidateNames = linkedSetOf(resId.flatName, resId.name).filter { it.isNotBlank() }
            var matched = 0
            for (entryName in candidateNames) {
                val found = AndroidImageImpl.getCachedIdentifier(ctx.resources, entryName, defType, pkg)
                if (found != 0) {
                    matched = found
                    break
                }
                if (defType == "drawable") {
                    val mipmap = AndroidImageImpl.getCachedIdentifier(ctx.resources, entryName, "mipmap", pkg)
                    if (mipmap != 0) {
                        matched = mipmap
                        break
                    }
                }
            }
            matched
        }
    } catch (_: Throwable) {
        0
    }

    private fun openAssetStream(ctx: Context, resId: ResourceID) = candidateClasspathPaths(resId)
        .asSequence()
        .mapNotNull { rel ->
            val clean = rel.removePrefix("assets/").trimStart('/')
            try {
                ctx.assets.open(clean)
            } catch (_: Throwable) {
                null
            }
        }
        .firstOrNull()

    private fun assetExists(ctx: Context, resId: ResourceID): String? {
        for (rel in candidateClasspathPaths(resId)) {
            val clean = rel.removePrefix("assets/").trimStart('/')
            val opened = try {
                ctx.assets.open(clean).use { true }
            } catch (_: Throwable) {
                false
            }
            if (opened) return "file:///android_asset/$clean"
        }
        return null
    }

    override fun resolveClassLoader(): ClassLoader? = try {
        activeContext()?.classLoader
    } catch (_: Throwable) {
        null
    } ?: super.resolveClassLoader()

    override fun resolveString(resId: ResourceID): String? {
        val ctx = activeContext()
        if (ctx != null) {
            val id = lookupAndroidResId(ctx, resId)
            if (id != 0) {
                try {
                    return ctx.resources.getString(id)
                } catch (err: android.content.res.Resources.NotFoundException) {
                    android.util.Log.d("GenericUI", "String resource $id not found for ${resId.canonicalRelativePath}", err)
                }
            }
        }
        return super.resolveString(resId)
    }

    override fun resolveColor(resId: ResourceID): RgbaColor? {
        val ctx = activeContext()
        if (ctx != null) {
            val id = lookupAndroidResId(ctx, resId)
            if (id != 0) {
                try {
                    val argb = ctx.resources.getColor(id, ctx.theme)
                    val a = ((argb ushr 24) and 0xFF) / 255f
                    val r = (argb ushr 16) and 0xFF
                    val g = (argb ushr 8) and 0xFF
                    val b = argb and 0xFF
                    return RgbaColor(r, g, b, a)
                } catch (err: android.content.res.Resources.NotFoundException) {
                    android.util.Log.d("GenericUI", "Color resource $id not found for ${resId.canonicalRelativePath}", err)
                }
            }
        }
        return super.resolveColor(resId)
    }

    override fun resolveDimenPx(resId: ResourceID): Float? {
        val ctx = activeContext()
        if (ctx != null) {
            val id = lookupAndroidResId(ctx, resId)
            if (id != 0) {
                try {
                    return ctx.resources.getDimension(id)
                } catch (err: android.content.res.Resources.NotFoundException) {
                    android.util.Log.d("GenericUI", "Dimen resource $id not found for ${resId.canonicalRelativePath}", err)
                }
            }
        }
        return super.resolveDimenPx(resId)
    }

    override fun resolveBytes(resId: ResourceID): ByteArray? {
        val ctx = activeContext()
        if (ctx != null) {
            val id = lookupAndroidResId(ctx, resId)
            if (id != 0) {
                try {
                    return ctx.resources.openRawResource(id).use { it.readBytes() }
                } catch (err: android.content.res.Resources.NotFoundException) {
                    android.util.Log.d("GenericUI", "Raw resource $id not found for ${resId.canonicalRelativePath}", err)
                } catch (err: java.io.IOException) {
                    android.util.Log.w("GenericUI", "Failed reading raw resource $id for ${resId.canonicalRelativePath}", err)
                }
            }
            openAssetStream(ctx, resId)?.use { stream ->
                return stream.readBytes()
            }
        }
        return super.resolveBytes(resId)
    }

    override fun resolveUrl(resId: ResourceID): String {
        val ctx = activeContext()
        if (ctx != null) {
            val id = lookupAndroidResId(ctx, resId)
            if (id != 0) {
                return "android.resource://${ctx.packageName}/$id"
            }
            assetExists(ctx, resId)?.let { return it }
        }
        return super.resolveUrl(resId)
    }

    override suspend fun openResourceStream(resId: ResourceID): KNodeReadable? {
        val ctx = activeContext()
        if (ctx != null) {
            val id = lookupAndroidResId(ctx, resId)
            if (id != 0) {
                try {
                    val stream = ctx.resources.openRawResource(id)
                    return readableFromInputStream(stream)
                } catch (err: android.content.res.Resources.NotFoundException) {
                    android.util.Log.d("GenericUI", "Raw stream $id not found for ${resId.canonicalRelativePath}", err)
                }
            }
            for (rel in candidateClasspathPaths(resId)) {
                val clean = rel.removePrefix("assets/").trimStart('/')
                try {
                    val stream = ctx.assets.open(clean)
                    return readableFromInputStream(stream)
                } catch (err: java.io.IOException) {
                    android.util.Log.d("GenericUI", "Asset '$clean' not openable for ${resId.canonicalRelativePath}", err)
                }
            }
        }
        return super.openResourceStream(resId)
    }
}
