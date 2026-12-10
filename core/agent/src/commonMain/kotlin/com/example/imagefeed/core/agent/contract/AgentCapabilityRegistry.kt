package com.example.imagefeed.core.agent.contract

import kotlinx.serialization.json.JsonObject

fun interface AgentToolExecutor {
    suspend fun execute(arguments: JsonObject): AgentResponse
}

interface AgentToolHandler {
    val definition: AgentToolDefinition

    suspend fun execute(arguments: JsonObject): AgentResponse
}

interface AgentResourceHandler {
    val pool: BackpressurePool

    suspend fun read(uri: String): AgentResponse
}

interface AgentCapabilityHandler {
    suspend fun handle(request: AgentRequest): AgentResponse
}

sealed interface ToolLookupResult {
    data class Found(
        val handler: AgentToolHandler,
    ) : ToolLookupResult

    data object NotFound : ToolLookupResult
}

sealed interface ResourceLookupResult {
    data class Found(
        val handler: AgentResourceHandler,
    ) : ResourceLookupResult

    data object NotFound : ResourceLookupResult
}

interface AgentCapabilityRegistry {
    fun listTools(): List<AgentToolDefinition>

    fun listResources(): List<AgentResourceDefinition>

    fun listResourceTemplates(): List<AgentResourceTemplate>

    fun findTool(name: String): ToolLookupResult

    fun findResource(uri: String): ResourceLookupResult
}

class DefaultAgentCapabilityRegistry : AgentCapabilityRegistry {
    private val tools = linkedMapOf<String, AgentToolHandler>()
    private val staticResources = linkedMapOf<String, Pair<AgentResourceDefinition, AgentResourceHandler>>()
    private val templateResources = mutableListOf<TemplateEntry>()

    private data class TemplateEntry(
        val template: AgentResourceTemplate,
        val regex: Regex,
        val handler: AgentResourceHandler,
    )

    fun registerTool(handler: AgentToolHandler) {
        tools[handler.definition.name] = handler
    }

    fun registerTool(
        definition: AgentToolDefinition,
        executor: AgentToolExecutor,
    ) {
        registerTool(
            object : AgentToolHandler {
                override val definition: AgentToolDefinition = definition

                override suspend fun execute(arguments: JsonObject): AgentResponse = executor.execute(arguments)
            },
        )
    }

    fun registerResource(
        definition: AgentResourceDefinition,
        handler: AgentResourceHandler,
    ) {
        staticResources[definition.uri] = definition to handler
    }

    fun registerResourceTemplate(
        template: AgentResourceTemplate,
        handler: AgentResourceHandler,
    ) {
        val regex = compileUriTemplate(template.uriTemplate)
        templateResources.add(TemplateEntry(template = template, regex = regex, handler = handler))
    }

    override fun listTools(): List<AgentToolDefinition> = tools.values.map { it.definition }

    override fun listResources(): List<AgentResourceDefinition> = staticResources.values.map { it.first }

    override fun listResourceTemplates(): List<AgentResourceTemplate> = templateResources.map { it.template }

    override fun findTool(name: String): ToolLookupResult =
        when (val handler = tools[name]) {
            null -> ToolLookupResult.NotFound
            else -> ToolLookupResult.Found(handler)
        }

    override fun findResource(uri: String): ResourceLookupResult {
        val staticMatch = staticResources[uri]
        if (staticMatch != null) {
            return ResourceLookupResult.Found(staticMatch.second)
        }
        val templateMatch = templateResources.firstOrNull { it.regex.matches(uri) }
        return if (templateMatch != null) {
            ResourceLookupResult.Found(templateMatch.handler)
        } else {
            ResourceLookupResult.NotFound
        }
    }

    private fun compileUriTemplate(uriTemplate: String): Regex {
        val builder = StringBuilder("^")
        var index = 0
        var done = false
        while (index < uriTemplate.length && !done) {
            val openBrace = uriTemplate.indexOf('{', startIndex = index)
            val closeBrace =
                if (openBrace != -1) {
                    uriTemplate.indexOf('}', startIndex = openBrace + 1)
                } else {
                    -1
                }
            if (openBrace == -1 || closeBrace == -1) {
                builder.append(Regex.escape(uriTemplate.substring(index)))
                done = true
            } else {
                if (openBrace > index) {
                    builder.append(Regex.escape(uriTemplate.substring(index, openBrace)))
                }
                builder.append("([^/]+)")
                index = closeBrace + 1
            }
        }
        builder.append('$')
        return Regex(builder.toString())
    }
}
