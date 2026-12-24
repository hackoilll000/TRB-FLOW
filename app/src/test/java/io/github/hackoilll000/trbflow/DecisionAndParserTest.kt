package io.github.hackoilll000.trbflow

import io.github.hackoilll000.trbflow.core.model.CommandType
import io.github.hackoilll000.trbflow.core.model.ObservationSource
import io.github.hackoilll000.trbflow.core.model.ScreenObservation
import io.github.hackoilll000.trbflow.core.text.FuzzyMatcher
import io.github.hackoilll000.trbflow.domain.commands.CommandParser
import io.github.hackoilll000.trbflow.domain.commands.OfflineCodeGenerator
import io.github.hackoilll000.trbflow.domain.decision.DecisionEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DecisionAndParserTest {

    private val emptyObs = ScreenObservation(ObservationSource.NONE)

    @Test
    fun `hinglish code likh creates write_code plan with ZArchiver`() {
        val plan = DecisionEngine.buildOfflineFallbackPlan("ZArchiver kholo aur python calculator code likh", emptyObs)
        assertTrue(plan.commands.any { it.type == CommandType.WRITE_CODE })
        val writeCmd = plan.commands.first { it.type == CommandType.WRITE_CODE }
        assertEquals("ZArchiver", writeCmd.args["app"])
        assertTrue(writeCmd.args["name"]?.endsWith(".py") == true)
        assertTrue(writeCmd.args["code"]?.contains("def ") == true)
    }

    @Test
    fun `open gallery and find dog plans multi step open and find`() {
        val plan = DecisionEngine.buildOfflineFallbackPlan("open gallery and find an image of a dog", emptyObs)
        assertEquals(CommandType.OPEN_APPLICATION, plan.commands[0].type)
        assertEquals("gallery", plan.commands[0].args["app"])
        val findCmd = plan.commands.first { it.type == CommandType.FIND_IN_APP }
        assertEquals("dog", findCmd.args["query"])
    }

    @Test
    fun `extracts fenced code block from llm response into write_code`() {
        val llmOut = """
            Here is your script:
            ```python
            print("hello trb flow")
            ```
        """.trimIndent()
        val plan = DecisionEngine.parseOrFallback(llmOut, "write python code", emptyObs)
        assertEquals(CommandType.WRITE_CODE, plan.commands.first().type)
        assertTrue(plan.commands.first().args["code"]?.contains("hello trb flow") == true)
    }

    @Test
    fun `command parser handles quoted args and verbs`() {
        val cmd = CommandParser.parseLine("open_app \"ZArchiver\"", 0).getOrThrow()!!
        assertEquals(CommandType.OPEN_APPLICATION, cmd.type)
        assertEquals("ZArchiver", cmd.args["app"])
    }

    @Test
    fun `fuzzy matcher fixes app typos`() {
        val zaScore = FuzzyMatcher.similarityScore("Zarchivr", "ZArchiver")
        val chromeScore = FuzzyMatcher.similarityScore("Zarchivr", "Chrome")
        assertTrue(zaScore >= 75 && zaScore > chromeScore)
    }

    @Test
    fun `offline code generator detects html kotlin and python`() {
        val py = OfflineCodeGenerator.generateForGoal("python fibonacci code likh")
        val html = OfflineCodeGenerator.generateForGoal("html portfolio webpage banao")
        assertTrue(py.fileName.endsWith(".py"))
        assertTrue(html.fileName.endsWith(".html"))
    }

    @Test
    fun `calculator goal generates tailored python calculator file`() {
        val calc = OfflineCodeGenerator.generateForGoal("ZArchiver me Python calculator code likh")
        assertEquals("trb_calculator.py", calc.fileName)
        assertTrue(calc.code.contains("calculate("))
    }

    @Test
    fun `task event ids are strictly unique even at same timestamp`() {
        val e1 = io.github.hackoilll000.trbflow.core.model.TaskEvent(
            actor = "User",
            summary = "hello",
            riskLevel = io.github.hackoilll000.trbflow.core.model.RiskLevel.LOW,
            timestampMs = 1000L,
        )
        val e2 = io.github.hackoilll000.trbflow.core.model.TaskEvent(
            actor = "User",
            summary = "hello",
            riskLevel = io.github.hackoilll000.trbflow.core.model.RiskLevel.LOW,
            timestampMs = 1000L,
        )
        assertTrue(e1.id != e2.id)
    }
}
