package com.homoauctus.alterego.hh.agent

import com.homoauctus.alterego.hh.model.InputItem
import com.homoauctus.alterego.hh.risk.RiskCategory
import com.homoauctus.alterego.hh.screen.Bounds
import com.homoauctus.alterego.hh.screen.ScreenSnapshot
import com.homoauctus.alterego.hh.screen.TreeCompressor
import com.homoauctus.alterego.hh.screen.UiNode
import com.homoauctus.alterego.hh.security.AppAccessDecision
import com.homoauctus.alterego.hh.security.AppAccessPolicy
import com.homoauctus.alterego.hh.security.AppCapability
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppScopedToolAccessTest {
    private val screen = ScreenSnapshot(
        packageName = "com.example.restricted",
        displayWidth = 1080,
        displayHeight = 2400,
        elements = listOf(
            UiNode(
                windowId = 0,
                path = listOf(0),
                className = "android.widget.Button",
                text = "Open",
                contentDescription = null,
                hint = null,
                viewId = null,
                bounds = Bounds(100, 100, 300, 180),
                clickable = true,
                editable = false,
                password = false,
            ),
        ),
    )

    private fun call() = InputItem.FunctionCall("call-1", "tap", """{"index":1}""")

    @Test fun blockedAppControlNeverTouchesScreen() = runTest {
        val device = FakeDeviceController(listOf(screen))
        val gate = FakeUserGate()
        val policy = object : AppAccessPolicy {
            override suspend fun decision(packageName: String, capability: AppCapability) =
                if (packageName == screen.packageName && capability == AppCapability.SCREEN_CONTROL) AppAccessDecision.BLOCK
                else AppAccessDecision.ALLOW
        }
        val executor = ToolExecutor(device, gate, appAccessPolicy = policy)
        val result = executor.execute(call(), TreeCompressor.compress(screen))
        assertTrue(result.output.contains("Blocked by your app-specific access policy"))
        assertFalse(device.calls.any { it.startsWith("tap(") })
        assertTrue(gate.confirms.isEmpty())
    }

    @Test fun blockedPressKeyNeverTriggersGlobalAction() = runTest {
        val device = FakeDeviceController(listOf(screen))
        val gate = FakeUserGate()
        val policy = object : AppAccessPolicy {
            override suspend fun decision(packageName: String, capability: AppCapability) =
                if (capability == AppCapability.SCREEN_CONTROL) AppAccessDecision.BLOCK
                else AppAccessDecision.ALLOW
        }
        val executor = ToolExecutor(device, gate, appAccessPolicy = policy)
        val call = InputItem.FunctionCall("call-key", "press_key", """{"key":"home"}""")
        val result = executor.execute(call, TreeCompressor.compress(screen))
        assertTrue(result.output.contains("Blocked by your app-specific access policy"))
        assertFalse(device.calls.any { it.startsWith("globalAction(") })
        assertTrue(gate.confirms.isEmpty())
    }

    @Test fun askPolicyConfirmsBeforeTouchAndCanBeDeclined() = runTest {
        val device = FakeDeviceController(listOf(screen))
        val gate = FakeUserGate().also { it.confirmResult = false }
        val policy = object : AppAccessPolicy {
            override suspend fun decision(packageName: String, capability: AppCapability) = AppAccessDecision.ASK
        }
        val executor = ToolExecutor(device, gate, appAccessPolicy = policy)
        val result = executor.execute(call(), TreeCompressor.compress(screen))
        assertEquals("CANCELLED by user", result.output)
        assertEquals(RiskCategory.SECURITY, gate.confirms.single().first)
        assertFalse(device.calls.any { it.startsWith("tap(") })
    }
}
