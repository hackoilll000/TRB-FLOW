package com.example.domain.agent

import com.example.core.model.ActionResult
import com.example.core.model.AgentCommand
import com.example.core.model.ScreenObservation

/**
 * Clean domain abstraction replacing desktop input/capture backends with native Android APIs.
 */
interface AndroidInteractionEngine {
    suspend fun execute(command: AgentCommand): ActionResult
    suspend fun observeScreen(): ScreenObservation
    suspend fun pause()
    suspend fun resume()
    suspend fun stop()
}
