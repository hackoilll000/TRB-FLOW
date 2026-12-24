package io.github.hackoilll000.trbflow.domain.agent

import io.github.hackoilll000.trbflow.core.model.ActionResult
import io.github.hackoilll000.trbflow.core.model.AgentCommand
import io.github.hackoilll000.trbflow.core.model.ExecutionMode
import io.github.hackoilll000.trbflow.core.model.ScreenObservation

interface AndroidInteractionEngine {
    suspend fun observeCurrentScreen(): ScreenObservation
    suspend fun executeCommand(command: AgentCommand, mode: ExecutionMode): ActionResult
    suspend fun highlightTarget(normX: Int, normY: Int, label: String)
    suspend fun showLiveStatus(message: String)
    suspend fun clearHighlights()
    fun speakFeedback(message: String)
}
