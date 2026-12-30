package com.hotmail.shaundalco.opencloak.data

/** What this phone has found out about a server. Times are in milliseconds since 1970. */
data class Health(
    /** Whether the server answered the last check. */
    val answered: Boolean,
    /** How long the answer took. */
    val pingMs: Int = 0,
    /** The last time a full connection to it worked, or 0. */
    val workedAt: Long = 0,
    /** The last time it answered but a full connection did not work, or 0. */
    val failedAt: Long = 0,
) {
    fun failedLately(now: Long) = failedAt > workedAt && now - failedAt < FAILURE_MEMORY_MS

    fun workedLately(now: Long) = workedAt > failedAt && now - workedAt < SUCCESS_MEMORY_MS

    private companion object {
        const val FAILURE_MEMORY_MS = 6 * 60 * 60 * 1000L
        const val SUCCESS_MEMORY_MS = 7 * 24 * 60 * 60 * 1000L
    }
}

private const val SLOW_BPS = 10_000_000L
private const val PING_STEP_MS = 60

/** Orders servers by how likely they are to connect and work well from this phone. */
fun bestFirst(health: Map<String, Health>, now: Long): Comparator<VpnServer> =
    compareBy<VpnServer> { health[it.id]?.failedLately(now) == true }
        .thenBy { health[it.id]?.workedLately(now) != true }
        // 0 means that the list does not say.
        .thenBy { it.speedBps in 1 until SLOW_BPS }
        // Small differences in ping are noise, so the feed's own score decides between them.
        .thenBy { (health[it.id]?.pingMs ?: Int.MAX_VALUE) / PING_STEP_MS }
        .thenByDescending { it.score }
        .thenBy { it.id }
