package com.homoauctus.alterego.hh.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolPerformanceTrackerTest {
    @Test fun summarizesDurationsAndFailures() {
        val tracker = ToolPerformanceTracker(capacity = 100)
        tracker.record(ToolPerformanceSample("tap", 10, AuditOutcome.SUCCEEDED))
        tracker.record(ToolPerformanceSample("tap", 20, AuditOutcome.FAILED))
        tracker.record(ToolPerformanceSample("tap", 30, AuditOutcome.SUCCEEDED))
        val summary = tracker.summaries().single()
        assertEquals(3, summary.calls)
        assertEquals(1, summary.failures)
        assertEquals(20L, summary.averageMs)
        assertEquals(30L, summary.maxMs)
        assertEquals(30L, summary.p95Ms)
    }

    @Test fun trackerIsBoundedAndCanBeCleared() {
        val tracker = ToolPerformanceTracker(capacity = 100)
        repeat(150) { tracker.record(ToolPerformanceSample("scroll", it.toLong(), AuditOutcome.SUCCEEDED)) }
        assertEquals(100, tracker.recent(100).size)
        assertTrue(tracker.recent(100).first().durationMs > tracker.recent(100).last().durationMs)
        tracker.clear()
        assertTrue(tracker.summaries().isEmpty())
    }
}
