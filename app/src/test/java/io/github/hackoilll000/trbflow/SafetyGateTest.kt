package io.github.hackoilll000.trbflow

import io.github.hackoilll000.trbflow.core.model.AgentCommand
import io.github.hackoilll000.trbflow.core.model.CommandType
import io.github.hackoilll000.trbflow.core.model.ExecutionMode
import io.github.hackoilll000.trbflow.core.model.ObservationSource
import io.github.hackoilll000.trbflow.core.model.RiskLevel
import io.github.hackoilll000.trbflow.core.model.ScreenObservation
import io.github.hackoilll000.trbflow.core.model.UiNodeInfo
import io.github.hackoilll000.trbflow.domain.safety.SafetyGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyGateTest {

    @Test
    fun `blocks typing into password fields`() {
        val obs = ScreenObservation(
            source = ObservationSource.ACCESSIBILITY_TREE,
            nodes = listOf(
                UiNodeInfo(
                    id = 3,
                    label = "••••",
                    className = "android.widget.EditText",
                    isClickable = true,
                    isEditable = true,
                    isPassword = true,
                    packageName = "com.bank.app",
                    normCenterX = 500,
                    normCenterY = 400,
                )
            ),
        )
        val cmd = AgentCommand(0, CommandType.TYPE_TEXT, "type_text node_id:3 \"secret\"", mapOf("node_id" to "3", "text" to "secret"))
        val decision = SafetyGate.evaluate(cmd, ExecutionMode.ASSISTED, obs, true)
        assertFalse(decision.allowed)
        assertEquals(RiskLevel.BLOCKED, decision.riskLevel)
    }

    @Test
    fun `blocks cleartext external http urls`() {
        val cmd = AgentCommand(0, CommandType.OPEN_URL, "open_url \"http://example.com\"", mapOf("url" to "http://example.com"))
        val decision = SafetyGate.evaluate(cmd, ExecutionMode.ASSISTED, ScreenObservation(ObservationSource.NONE), true)
        assertFalse(decision.allowed)
    }

    @Test
    fun `allows write_code cleanly in assisted mode without stalling`() {
        val cmd = AgentCommand(0, CommandType.WRITE_CODE, "write_code \"app.py\"", mapOf("name" to "app.py", "app" to "ZArchiver"))
        val decision = SafetyGate.evaluate(cmd, ExecutionMode.ASSISTED, ScreenObservation(ObservationSource.NONE), true)
        assertTrue(decision.allowed)
        assertFalse(decision.requiresConfirmation)
    }
}
