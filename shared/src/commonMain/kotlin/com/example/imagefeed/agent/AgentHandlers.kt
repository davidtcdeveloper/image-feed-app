package com.example.imagefeed.agent

import com.example.imagefeed.core.agent.contract.AgentCapabilityRegistry
import com.example.imagefeed.core.agent.contract.DefaultAgentCapabilityRegistry

internal object AgentHandlers {
    fun buildRegistry(deps: AgentHandlerDeps): AgentCapabilityRegistry =
        DefaultAgentCapabilityRegistry().apply {
            registerFeedHandlers(deps)
            registerSearchHandlers(deps)
            registerDetailsHandlers(deps)
            registerCollectionHandlers(deps)
            registerProfileHandlers(deps)
            registerFavoriteHandlers(deps)
        }
}
