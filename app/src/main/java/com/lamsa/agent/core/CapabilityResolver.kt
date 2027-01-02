package com.lamsa.agent.core

/**
 * Stage-1 master-plan gate: every tool execution must pass through [CapabilityResolver] before it
 * reaches a module, and every outcome (success/failure) is recorded back into it.
 *
 * Pure JVM and thread-safe. States follow the forensic taxonomy of the master plan:
 * AVAILABLE / READY / NEEDS_PERMISSION / NOT_INSTALLED / UNAVAILABLE / DEGRADED / FAILED.
 */
enum class ResolverState {
    /** The capability is registered and usable right now. */
    AVAILABLE,
    /** Probed and confirmed working (a real check passed, e.g. tools/list succeeded). */
    READY,
    /** Present but blocked on a user-level permission or Settings toggle. */
    NEEDS_PERMISSION,
    /** The backing binary/runtime/package is not installed on this device. */
    NOT_INSTALLED,
    /** Never usable on this device/platform. */
    UNAVAILABLE,
    /** Usable but degraded (partial support, fallback path active). */
    DEGRADED,
    /** Last execution failed; kept for diagnostics until a success clears it. */
    FAILED,
}

/** Probes one capability at resolve time. Pure logic; no I/O unless the probe itself owns it. */
interface CapabilityProbe {
    val id: String
    val version: Int
    /** Tool names this capability guards; a resolver check on any of them enforces this probe. */
    val tools: Set<String>
    fun probe(): ResolverState
}

/** One resolved capability with its live history. */
data class CapabilitySnapshot(
    val id: String,
    val version: Int,
    val state: ResolverState,
    val enabled: Boolean,
    val lastSuccessAtMs: Long?,
    val lastFailureAtMs: Long?,
    val lastFailureReason: String?,
)

/** Thrown by [CapabilityResolver.require] when a capability must not execute. */
class CapabilityNotReadyException(val id: String, state: ResolverState, reason: String) :
    IllegalStateException("capability '$id' is $state: $reason")

class CapabilityResolver(
    probes: List<CapabilityProbe> = emptyList(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()
    private val states = HashMap<String, ResolverState>()
    private val enabled = HashMap<String, Boolean>()
    private val versions = HashMap<String, Int>()
    private val lastSuccess = HashMap<String, Long>()
    private val lastFailure = HashMap<String, Long>()
    private val lastFailureReason = HashMap<String, String>()
    private val toolsToCapability = HashMap<String, String>()

    init {
        probes.forEach { register(it) }
    }

    fun register(probe: CapabilityProbe) {
        synchronized(lock) {
            versions[probe.id] = probe.version
            enabled[probe.id] = enabled[probe.id] ?: true
            if (states[probe.id] == null || states[probe.id] == ResolverState.FAILED) {
                states[probe.id] = runCatching { probe.probe() }
                    .getOrElse { ResolverState.FAILED }
            }
            probe.tools.forEach { toolsToCapability[it] = probe.id }
        }
    }

    /** Resolves the current snapshot for a capability. Unknown ids resolve as NOT_INSTALLED. */
    fun resolve(id: String): CapabilitySnapshot = synchronized(lock) {
        CapabilitySnapshot(
            id = id,
            version = versions[id] ?: 0,
            state = states[id] ?: ResolverState.NOT_INSTALLED,
            enabled = enabled[id] ?: false,
            lastSuccessAtMs = lastSuccess[id],
            lastFailureAtMs = lastFailure[id],
            lastFailureReason = lastFailureReason[id],
        )
    }

    /** User-level enable/disable (Settings). A disabled capability resolves as UNAVAILABLE. */
    fun setEnabled(id: String, on: Boolean) = synchronized(lock) {
        if (versions.containsKey(id)) {
            enabled[id] = on
            if (on && states[id] == ResolverState.UNAVAILABLE) states[id] = ResolverState.AVAILABLE
            if (!on) states[id] = ResolverState.UNAVAILABLE
        }
    }

    fun isEnabled(id: String): Boolean = synchronized(lock) { enabled[id] ?: false }

    /**
     * The dispatch-time gate: returns a denial reason for a tool that must not run, or null when
     * the tool may execute. Unknown tool names pass (they are still gated by the capability
     * enforcer and by module registration); registered ones never bypass this check.
     */
    fun checkTool(toolName: String): String? {
        val id = synchronized(lock) { toolsToCapability[toolName] } ?: return null
        val snapshot = resolve(id)
        if (!snapshot.enabled) return "BLOCKED: capability '$id' is disabled in Lamsa Settings."
        return when (snapshot.state) {
            ResolverState.AVAILABLE, ResolverState.READY, ResolverState.DEGRADED -> null
            ResolverState.NEEDS_PERMISSION ->
                "BLOCKED: capability '$id' needs a permission or Settings toggle before use."
            ResolverState.NOT_INSTALLED ->
                "BLOCKED: capability '$id' is not installed on this device."
            ResolverState.UNAVAILABLE ->
                "BLOCKED: capability '$id' is unavailable on this device."
            ResolverState.FAILED ->
                "BLOCKED: capability '$id' failed on its last run (${snapshot.lastFailureReason ?: "unknown"}); retry later."
        }
    }

    /** Strict variant: throws instead of returning a denial string. */
    fun require(toolName: String) {
        val denial = checkTool(toolName) ?: return
        val id = synchronized(lock) { toolsToCapability[toolName] } ?: toolName
        throw CapabilityNotReadyException(id, resolve(id).state, denial)
    }

    /** Records a successful execution; clears FAILED/DEGRADED back to AVAILABLE. */
    fun recordSuccess(toolName: String) = synchronized(lock) {
        val id = toolsToCapability[toolName] ?: return@synchronized
        lastSuccess[id] = clock()
        lastFailureReason.remove(id)
        if (states[id] == ResolverState.FAILED || states[id] == ResolverState.DEGRADED) {
            states[id] = ResolverState.AVAILABLE
        }
    }

    /** Records a resource-level error without turning a later 404/403 into a capability-wide block. */
    fun noteError(toolName: String, reason: String) = synchronized(lock) {
        val id = toolsToCapability[toolName] ?: return@synchronized
        lastFailure[id] = clock()
        lastFailureReason[id] = reason.take(MAX_REASON_CHARS)
        if (states[id] != ResolverState.FAILED) states[id] = ResolverState.DEGRADED
    }

    /** Records a failed execution; the capability stays blocked until a success clears it. */
    fun recordFailure(toolName: String, reason: String) = synchronized(lock) {
        val id = toolsToCapability[toolName] ?: return@synchronized
        lastFailure[id] = clock()
        lastFailureReason[id] = reason.take(MAX_REASON_CHARS)
        states[id] = ResolverState.FAILED
    }

    companion object {
        private const val MAX_REASON_CHARS = 200

        /**
         * Builds a resolver that guards every tool the given modules actually offer: a tool counts
         * as NEEDS_PERMISSION while it is not in its module's offered set, AVAILABLE once offered.
         */
        fun forModules(modules: List<ToolModule>): CapabilityResolver = CapabilityResolver(
            modules.filter { it.offered.isNotEmpty() }.map { module ->
                object : CapabilityProbe {
                    override val id = "module_${module.javaClass.simpleName.lowercase()}"
                    override val version = 1
                    override val tools = module.offered
                    override fun probe(): ResolverState =
                        if (module.offered.isNotEmpty()) ResolverState.AVAILABLE else ResolverState.NEEDS_PERMISSION
                }
            },
        )
    }
}
