package com.homoauctus.alterego.hh.security

import kotlin.math.ceil
import java.util.ArrayDeque

/** A bounded, in-memory measurement. It contains no prompt, user text, arguments or screen content. */
data class ToolPerformanceSample(
    val tool: String,
    val durationMs: Long,
    val outcome: AuditOutcome,
)

data class ToolPerformanceSummary(
    val tool: String,
    val calls: Int,
    val failures: Int,
    val averageMs: Long,
    val p95Ms: Long,
    val maxMs: Long,
)

class ToolPerformanceTracker(private val capacity: Int = 2_000) {
    private val lock = Any()
    private val samples = ArrayDeque<ToolPerformanceSample>()

    init { require(capacity in 100..20_000) }

    fun record(sample: ToolPerformanceSample) = synchronized(lock) {
        samples.addLast(sample.copy(durationMs = sample.durationMs.coerceAtLeast(0)))
        while (samples.size > capacity) samples.removeFirst()
    }

    fun summaries(): List<ToolPerformanceSummary> = synchronized(lock) {
        samples.groupBy { it.tool }.map { (tool, rows) ->
            val sorted = rows.map { it.durationMs }.sorted()
            val p95Index = (ceil(sorted.size * 0.95).toInt() - 1).coerceIn(0, sorted.lastIndex)
            ToolPerformanceSummary(
                tool = tool,
                calls = rows.size,
                failures = rows.count { it.outcome == AuditOutcome.FAILED || it.outcome == AuditOutcome.CANCELLED },
                averageMs = sorted.sum() / sorted.size,
                p95Ms = sorted[p95Index],
                maxMs = sorted.last(),
            )
        }.sortedByDescending { it.calls }
    }

    fun recent(limit: Int = 100): List<ToolPerformanceSample> = synchronized(lock) {
        require(limit in 1..capacity)
        samples.toList().takeLast(limit).asReversed()
    }

    fun clear() = synchronized(lock) { samples.clear() }
}
