package com.nexustools.genericui.android

import com.nexustools.knode.jest.dsl.JestLifecycleHook
import com.nexustools.knode.jest.dsl.JestLifecyclePhase
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.JestTestCase
import com.nexustools.knode.jest.dsl.JestTestModifier
import com.nexustools.knode.jest.mock.JestController
import com.nexustools.knode.jest.runner.JestRunConfig
import com.nexustools.knode.jest.runner.JestRunnerEngine
import com.nexustools.knode.jest.runner.JestTestStatus
import java.util.Properties
import java.util.function.Function
import java.util.function.Supplier
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.annotation.ResourcesMode
import org.robolectric.annotation.SQLiteMode
import org.robolectric.android.AndroidSdkShadowMatcher
import org.robolectric.config.AndroidConfigurer
import org.robolectric.interceptors.AndroidInterceptors
import org.robolectric.internal.AndroidSandbox
import org.robolectric.internal.DefaultManifestFactory
import org.robolectric.internal.ManifestIdentifier
import org.robolectric.internal.SandboxManager
import org.robolectric.internal.bytecode.ClassHandlerBuilder
import org.robolectric.internal.bytecode.InstrumentationConfiguration
import org.robolectric.internal.bytecode.Interceptors
import org.robolectric.internal.bytecode.ShadowProviders
import org.robolectric.manifest.AndroidManifest
import org.robolectric.pluginapi.SdkPicker
import org.robolectric.pluginapi.config.ConfigurationStrategy
import org.robolectric.pluginapi.config.GlobalConfigProvider
import org.robolectric.plugins.SdkCollection
import org.robolectric.util.inject.Injector

/**
 * Pure JUnit-free Robolectric runtime sandbox for `:mobile` `androidHostTest` suites
 * executed under `knode:jest`.
 */
internal object MobileRobolectricJestSandbox {

    private object SandboxHostTarget {
        @Suppress("unused")
        fun anchor() = Unit
    }

    private data class PreparedEnvironment(
        val sandbox: AndroidSandbox,
        val configuration: ConfigurationStrategy.Configuration,
        val manifest: AndroidManifest
    )

    private class PreparedTest(
        val index: Int,
        val ownerNodes: List<JestSuiteNode>,
        val testCase: JestTestCase,
        val beforeEachHooks: List<JestLifecycleHook>,
        val afterEachHooks: List<JestLifecycleHook>,
        val effectiveTimeoutMs: Long
    )

    private class SandboxedExecutor : Function<Array<Any?>, Any?> {
        private var sandbox: AndroidSandbox? = null
        private var configuration: ConfigurationStrategy.Configuration? = null
        private var appManifest: AndroidManifest? = null
        private var suiteName: String = ""
        private val preparedTests = mutableListOf<PreparedTest>()
        private val invokedBeforeAllNodes = linkedSetOf<JestSuiteNode>()
        private val nodesForAfterAll = mutableListOf<JestSuiteNode>()
        private val jestController = JestController()

        override fun apply(args: Array<Any?>): Any? = when (args[0] as String) {
            ACTION_INIT -> handleInit(args)
            ACTION_RUN_TEST -> handleRunTest(args[1] as Int)
            ACTION_TEARDOWN -> handleTeardown()
            else -> error("Unknown MobileRobolectricJestSandbox action: ${args[0]}")
        }

        private fun handleInit(args: Array<Any?>): List<Map<String, Any?>> {
            sandbox = args[1] as AndroidSandbox
            configuration = args[2] as ConfigurationStrategy.Configuration
            appManifest = args[3] as AndroidManifest
            suiteName = args[4] as String
            val providerClassName = args[5] as String
            val timeoutMs = (args[6] as Number).toLong()

            val cls = Class.forName(providerClassName, true, sandbox!!.robolectricClassLoader)
            val ctor = cls.getDeclaredConstructor().apply { isAccessible = true }
            val provider = ctor.newInstance() as Supplier<*>
            val built = provider.get() as JestSuiteNode
            if (built.defaultTimeoutMs == null) {
                built.defaultTimeoutMs = timeoutMs
            }

            preparedTests.clear()
            invokedBeforeAllNodes.clear()
            nodesForAfterAll.clear()

            flattenTests(
                node = built,
                ownerChain = listOf(built),
                inheritedBeforeEach = emptyList(),
                inheritedAfterEach = emptyList(),
                defaultTimeout = timeoutMs
            )

            return preparedTests.map { prep ->
                mapOf(
                    "index" to prep.index,
                    "name" to prep.testCase.name,
                    "ancestors" to prep.testCase.ancestors,
                    "modifier" to prep.testCase.modifier.name,
                    "timeoutMs" to prep.effectiveTimeoutMs,
                    "concurrent" to prep.testCase.concurrent
                )
            }
        }

        private fun flattenTests(
            node: JestSuiteNode,
            ownerChain: List<JestSuiteNode>,
            inheritedBeforeEach: List<JestLifecycleHook>,
            inheritedAfterEach: List<JestLifecycleHook>,
            defaultTimeout: Long
        ) {
            val nodeBeforeEach = inheritedBeforeEach + node.hooks.filter { it.phase == JestLifecyclePhase.BEFORE_EACH }
            val nodeAfterEach = node.hooks.filter { it.phase == JestLifecyclePhase.AFTER_EACH } + inheritedAfterEach
            val effectiveDefault = node.defaultTimeoutMs ?: defaultTimeout

            if (node !in nodesForAfterAll) {
                nodesForAfterAll.add(node)
            }

            for (test in node.tests) {
                val idx = preparedTests.size
                val effectiveTimeout = if (test.timeoutMs != 5000L) test.timeoutMs else effectiveDefault
                preparedTests.add(
                    PreparedTest(
                        index = idx,
                        ownerNodes = ownerChain,
                        testCase = test,
                        beforeEachHooks = nodeBeforeEach,
                        afterEachHooks = nodeAfterEach,
                        effectiveTimeoutMs = effectiveTimeout
                    )
                )
            }

            for (child in node.children) {
                flattenTests(
                    node = child,
                    ownerChain = ownerChain + child,
                    inheritedBeforeEach = nodeBeforeEach,
                    inheritedAfterEach = nodeAfterEach,
                    defaultTimeout = effectiveDefault
                )
            }
        }

        private fun handleRunTest(testIndex: Int): Throwable? {
            val prep = preparedTests[testIndex]
            val activeSandbox = sandbox ?: error("Robolectric sandbox not initialized")
            val cfg = configuration ?: error("Robolectric configuration not initialized")
            val manifest = appManifest ?: error("Robolectric manifest not initialized")

            var capturedFailure: Throwable? = null
            activeSandbox.runOnMainThread {
                val prevCl = Thread.currentThread().contextClassLoader
                Thread.currentThread().contextClassLoader = activeSandbox.robolectricClassLoader
                val env = activeSandbox.testEnvironment
                val tempDirName = sanitizeTempDir("${suiteName}_${prep.testCase.name}")
                var setUpOk = false
                try {
                    env.setUpApplicationState(tempDirName, cfg, manifest)
                    setUpOk = true

                    for (owner in prep.ownerNodes) {
                        if (invokedBeforeAllNodes.add(owner)) {
                            for (hook in owner.hooks) {
                                if (hook.phase == JestLifecyclePhase.BEFORE_ALL) {
                                    runBlocking {
                                        withTimeout(hook.timeoutMs.coerceAtLeast(1L)) {
                                            hook.block()
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val singleSuite = JestSuiteNode(
                        name = prep.testCase.ancestors.firstOrNull() ?: suiteName,
                        modifier = JestTestModifier.NORMAL,
                        filePath = prep.testCase.filePath,
                        parent = null
                    )
                    singleSuite.defaultTimeoutMs = prep.effectiveTimeoutMs
                    for (hook in prep.beforeEachHooks) {
                        singleSuite.addHook(hook)
                    }
                    singleSuite.addTest(
                        JestTestCase(
                            name = prep.testCase.name,
                            ancestors = prep.testCase.ancestors,
                            timeoutMs = prep.effectiveTimeoutMs,
                            retries = prep.testCase.retries,
                            modifier = prep.testCase.modifier,
                            concurrent = false,
                            filePath = prep.testCase.filePath,
                            block = prep.testCase.block
                        )
                    )
                    for (hook in prep.afterEachHooks) {
                        singleSuite.addHook(hook)
                    }

                    val engine = JestRunnerEngine(
                        config = JestRunConfig(timeoutMs = prep.effectiveTimeoutMs),
                        reporters = emptyList(),
                        jestController = jestController
                    )
                    val report = runBlocking {
                        engine.run(listOf(singleSuite))
                    }
                    val failedOutcome = report.outcomes.firstOrNull { it.status == JestTestStatus.FAILED }
                    if (failedOutcome != null) {
                        capturedFailure = failedOutcome.error
                            ?: AssertionError(failedOutcome.failureMessage ?: "Test failed")
                    }
                } catch (t: Throwable) {
                    capturedFailure = t
                } finally {
                    if (setUpOk) {
                        try {
                            env.tearDownApplication()
                        } catch (tearErr: Throwable) {
                            if (capturedFailure == null) {
                                capturedFailure = tearErr
                            } else {
                                capturedFailure!!.addSuppressed(tearErr)
                            }
                        }
                    }
                    try {
                        env.resetState()
                    } catch (resetErr: Throwable) {
                        if (capturedFailure == null) {
                            capturedFailure = resetErr
                        } else {
                            capturedFailure!!.addSuppressed(resetErr)
                        }
                    }
                    Thread.currentThread().contextClassLoader = prevCl
                }
            }
            return capturedFailure
        }

        private fun handleTeardown(): Throwable? {
            val activeSandbox = sandbox ?: return null
            var capturedFailure: Throwable? = null
            activeSandbox.runOnMainThread {
                val prevCl = Thread.currentThread().contextClassLoader
                Thread.currentThread().contextClassLoader = activeSandbox.robolectricClassLoader
                try {
                    for (node in nodesForAfterAll.asReversed()) {
                        if (node in invokedBeforeAllNodes) {
                            for (hook in node.hooks) {
                                if (hook.phase == JestLifecyclePhase.AFTER_ALL) {
                                    try {
                                        runBlocking {
                                            withTimeout(hook.timeoutMs.coerceAtLeast(1L)) {
                                                hook.block()
                                            }
                                        }
                                    } catch (t: Throwable) {
                                        if (capturedFailure == null) {
                                            capturedFailure = t
                                        } else {
                                            capturedFailure!!.addSuppressed(t)
                                        }
                                    }
                                }
                            }
                        }
                    }
                } finally {
                    Thread.currentThread().contextClassLoader = prevCl
                }
            }
            return capturedFailure
        }

        private fun sanitizeTempDir(raw: String): String {
            val cleaned = raw.replace(Regex("[^a-zA-Z0-9.-]"), "_")
            return if (cleaned.length > 120) cleaned.substring(0, 120) else cleaned
        }
    }

    private const val ACTION_INIT = "INIT"
    private const val ACTION_RUN_TEST = "RUN_TEST"
    private const val ACTION_TEARDOWN = "TEARDOWN"

    private val sandboxCache = LinkedHashMap<Int, PreparedEnvironment>()
    private val envRefCounts = LinkedHashMap<PreparedEnvironment, Int>()
    private val cacheLock = Any()

    init {
        if (System.getProperty("org.bouncycastle.rsa.max_mr_tests") == null) {
            System.setProperty("org.bouncycastle.rsa.max_mr_tests", "0")
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun suite(
        name: String,
        providerClassName: String,
        sdk: Int = 35,
        perTestTimeoutMs: Long = 30_000L,
        filePath: String? = null
    ): JestSuiteNode {
        var activePrepared = prepareEnvironment(sdk)
        val executorClass = activePrepared.sandbox.bootstrappedClass<Function<Array<Any?>, Any?>>(
            SandboxedExecutor::class.java
        )
        var activeExecutor = executorClass.getDeclaredConstructor().apply { isAccessible = true }.newInstance()

        val testDescriptors = activeExecutor.apply(
            arrayOf(
                ACTION_INIT,
                activePrepared.sandbox,
                activePrepared.configuration,
                activePrepared.manifest,
                name,
                providerClassName,
                perTestTimeoutMs
            )
        ) as List<Map<String, Any?>>

        val rootNode = JestSuiteNode(
            name = name,
            modifier = JestTestModifier.NORMAL,
            filePath = filePath,
            parent = null
        )
        rootNode.defaultTimeoutMs = perTestTimeoutMs

        rootNode.addHook(
            JestLifecycleHook(JestLifecyclePhase.BEFORE_ALL, perTestTimeoutMs) {
                if (activePrepared.sandbox.isShutdown) {
                    val fresh = prepareEnvironment(sdk)
                    val freshExecutorClass = fresh.sandbox.bootstrappedClass<Function<Array<Any?>, Any?>>(
                        SandboxedExecutor::class.java
                    )
                    val freshExecutor = freshExecutorClass.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
                    freshExecutor.apply(
                        arrayOf(
                            ACTION_INIT,
                            fresh.sandbox,
                            fresh.configuration,
                            fresh.manifest,
                            name,
                            providerClassName,
                            perTestTimeoutMs
                        )
                    )
                    activePrepared = fresh
                    activeExecutor = freshExecutor
                }
                retainEnvironment(sdk, activePrepared)
            }
        )

        val nodesByAncestors = LinkedHashMap<List<String>, JestSuiteNode>()
        nodesByAncestors[listOf(name)] = rootNode

        for (desc in testDescriptors) {
            val testIdx = (desc["index"] as Number).toInt()
            val testName = desc["name"] as String
            val ancestors = desc["ancestors"] as List<String>
            val modifier = JestTestModifier.valueOf(desc["modifier"] as String)
            val timeoutMs = (desc["timeoutMs"] as Number).toLong()
            val concurrent = desc["concurrent"] as Boolean

            val ownerNode = ensureSuiteNodeForAncestors(
                rootName = name,
                ancestors = ancestors,
                nodesByAncestors = nodesByAncestors,
                defaultTimeoutMs = perTestTimeoutMs,
                filePath = filePath
            )
            ownerNode.addTest(
                JestTestCase(
                    name = testName,
                    ancestors = ancestors,
                    timeoutMs = timeoutMs,
                    retries = ownerNode.resolveRetryTimes(),
                    modifier = modifier,
                    concurrent = concurrent,
                    filePath = filePath,
                    block = if (modifier == JestTestModifier.TODO) {
                        null
                    } else {
                        {
                            val failure = activeExecutor.apply(arrayOf(ACTION_RUN_TEST, testIdx)) as Throwable?
                            if (failure != null) {
                                throw failure
                            }
                        }
                    }
                )
            )
        }

        rootNode.addHook(
            JestLifecycleHook(JestLifecyclePhase.AFTER_ALL, perTestTimeoutMs) {
                try {
                    val failure = activeExecutor.apply(arrayOf(ACTION_TEARDOWN)) as Throwable?
                    if (failure != null) {
                        throw failure
                    }
                } finally {
                    releaseEnvironment(sdk, activePrepared)
                }
            }
        )

        return rootNode
    }

    private fun ensureSuiteNodeForAncestors(
        rootName: String,
        ancestors: List<String>,
        nodesByAncestors: LinkedHashMap<List<String>, JestSuiteNode>,
        defaultTimeoutMs: Long,
        filePath: String?
    ): JestSuiteNode {
        val existing = nodesByAncestors[ancestors]
        if (existing != null) return existing

        var currentKey = listOf(rootName)
        var currentNode = nodesByAncestors.getValue(currentKey)
        for (i in 1 until ancestors.size) {
            val segment = ancestors[i]
            val nextKey = currentKey + segment
            val child = nodesByAncestors.getOrPut(nextKey) {
                JestSuiteNode(
                    name = segment,
                    modifier = JestTestModifier.NORMAL,
                    filePath = filePath,
                    parent = currentNode
                ).also { created ->
                    created.defaultTimeoutMs = defaultTimeoutMs
                    currentNode.addChild(created)
                }
            }
            currentKey = nextKey
            currentNode = child
        }
        return currentNode
    }

    private fun prepareEnvironment(sdkLevel: Int): PreparedEnvironment =
        synchronized(cacheLock) {
            val existing = sandboxCache[sdkLevel]
            if (existing != null && !existing.sandbox.isShutdown) {
                return@synchronized existing
            }
            buildPreparedEnvironment(sdkLevel).also {
                sandboxCache[sdkLevel] = it
            }
        }

    private fun retainEnvironment(sdkLevel: Int, env: PreparedEnvironment) {
        synchronized(cacheLock) {
            sandboxCache[sdkLevel] = env
            envRefCounts[env] = (envRefCounts[env] ?: 0) + 1
        }
    }

    private fun releaseEnvironment(sdkLevel: Int, env: PreparedEnvironment) {
        val shouldShutdown = synchronized(cacheLock) {
            val next = (envRefCounts[env] ?: 1) - 1
            if (next <= 0) {
                envRefCounts.remove(env)
                if (sandboxCache[sdkLevel] === env) {
                    sandboxCache.remove(sdkLevel)
                }
                true
            } else {
                envRefCounts[env] = next
                false
            }
        }
        if (shouldShutdown && !env.sandbox.isShutdown) {
            try {
                env.sandbox.shutdown()
            } catch (_: Throwable) {
            }
        }
    }

    private fun buildPreparedEnvironment(sdkLevel: Int): PreparedEnvironment {
        val globalConfig = Config.Builder().setSdk(sdkLevel).build()
        val sandboxProps = Properties().apply {
            putAll(System.getProperties())
            setProperty("robolectric.graphicsMode", GraphicsMode.Mode.NATIVE.name)
            setProperty("robolectric.looperMode", LooperMode.Mode.PAUSED.name)
            setProperty("robolectric.sqliteMode", SQLiteMode.Mode.NATIVE.name)
            setProperty("robolectric.resourcesMode", ResourcesMode.Mode.BINARY.name)
        }
        val injector = Injector.Builder()
            .bind(Properties::class.java, sandboxProps)
            .bind(GlobalConfigProvider::class.java, GlobalConfigProvider { globalConfig })
            .build()

        val sandboxManager = injector.getInstance(SandboxManager::class.java)
        val sdkPicker = injector.getInstance(SdkPicker::class.java)
        val configurationStrategy = injector.getInstance(ConfigurationStrategy::class.java)
        val androidConfigurer = injector.getInstance(AndroidConfigurer::class.java)
        val shadowProviders = injector.getInstance(ShadowProviders::class.java)
        val classHandlerBuilder = injector.getInstance(ClassHandlerBuilder::class.java)

        val configuration = configurationStrategy.getConfig(
            SandboxHostTarget::class.java,
            SandboxHostTarget::class.java.getDeclaredMethod("anchor")
        )
        val roboConfig = configuration.get(Config::class.java)

        val buildProps = Properties()
        val propsStream = MobileRobolectricJestSandbox::class.java.getResourceAsStream(
            "/com/android/tools/test_config.properties"
        )
        if (propsStream != null) {
            propsStream.use { buildProps.load(it) }
        }
        val manifestFactory = DefaultManifestFactory(buildProps)
        val manifestIdentifier = manifestFactory.identify(roboConfig)
        val appManifest = createAndroidManifest(manifestIdentifier)

        val selectedSdks = sdkPicker.selectSdks(configuration, appManifest)
        val sdk = selectedSdks.lastOrNull()
            ?: injector.getInstance(SdkCollection::class.java).getSdk(sdkLevel)
        sdk.verifySupportedSdk(MobileRobolectricJestSandbox::class.java.name)

        val interceptors = Interceptors(AndroidInterceptors.all())
        val instrBuilder = InstrumentationConfiguration.newBuilder()
        val sysNotAcquire = System.getProperty("org.robolectric.packagesToNotAcquire", "")
        for (pkg in sysNotAcquire.split(',')) {
            if (pkg.isNotBlank()) {
                instrBuilder.doNotAcquirePackage(pkg.trim())
            }
        }
        androidConfigurer.configure(instrBuilder, interceptors)
        androidConfigurer.withConfig(instrBuilder, roboConfig)
        val instrConfig = instrBuilder.build()

        val sandbox = sandboxManager.getAndroidSandbox(
            instrConfig,
            sdk,
            ResourcesMode.Mode.BINARY,
            LooperMode.Mode.PAUSED,
            SQLiteMode.Mode.NATIVE,
            GraphicsMode.Mode.NATIVE
        )
        sandbox.updateModes(SQLiteMode.Mode.NATIVE)
        val shadowMap = shadowProviders.baseShadowMap.newBuilder().build()
        sandbox.replaceShadowMap(shadowMap)
        val classHandler = classHandlerBuilder.build(
            shadowMap,
            AndroidSdkShadowMatcher(sdk.apiLevel),
            interceptors
        )
        sandbox.configure(classHandler, interceptors)

        return PreparedEnvironment(
            sandbox = sandbox,
            configuration = configuration,
            manifest = appManifest
        )
    }

    private fun createAndroidManifest(identifier: ManifestIdentifier): AndroidManifest {
        val libs = identifier.libraries.map { createAndroidManifest(it) }
        return AndroidManifest(
            identifier.manifestFile,
            identifier.resDir,
            identifier.assetDir,
            libs,
            identifier.packageName,
            identifier.apkFile
        )
    }
}
