package com.example.imagefeed.core.agent.mcp

import com.example.imagefeed.core.agent.backpressure.BackpressureController
import com.example.imagefeed.core.agent.contract.AgentCapabilityRegistry
import com.example.imagefeed.core.agent.contract.AgentResponse
import com.example.imagefeed.core.agent.contract.ResourceLookupResult
import com.example.imagefeed.core.agent.contract.ToolLookupResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@OptIn(ExperimentalCoroutinesApi::class)
class McpProtocolAdapter(
    private val transport: FrameTransport,
    private val registry: AgentCapabilityRegistry,
    private val backpressureController: BackpressureController,
    private val serverInfo: McpServerInfo = McpServerInfo(),
) {
    private val stateDispatcher = Dispatchers.Default.limitedParallelism(1)
    private val activeJobs = mutableMapOf<String, Job>()
    private var initialized: Boolean = false
    private var logLevel: McpLogLevel = McpLogLevel.INFO

    suspend fun currentLogLevel(): McpLogLevel =
        withContext(stateDispatcher) {
            logLevel
        }

    suspend fun run() {
        coroutineScope {
            val outboundFrames = Channel<String>(capacity = Channel.UNLIMITED)
            val requestSupervisor = SupervisorJob(coroutineContext[Job])
            val requestScope = CoroutineScope(coroutineContext + requestSupervisor)
            val backpressureJob = launch { backpressureController.run() }
            val writerJob =
                launch {
                    for (frame in outboundFrames) {
                        transport.sendFrame(frame)
                    }
                }

            try {
                transport.receiveFrames().collect { rawLine ->
                    if (rawLine.isNotBlank()) {
                        handleRawLine(rawLine, scope = requestScope, outboundFrames = outboundFrames)
                    }
                }
                requestSupervisor.complete()
                requestSupervisor.join()
            } finally {
                backpressureController.close()
                backpressureJob.cancel()
                outboundFrames.close()
                writerJob.join()
            }
        }
    }

    private suspend fun handleRawLine(
        rawLine: String,
        scope: CoroutineScope,
        outboundFrames: Channel<String>,
    ) {
        when (val frame = McpFrameCodec.parseFrame(rawLine)) {
            is ParsedFrame.Error ->
                outboundFrames.send(JsonRpcWire.encodeError(frame.id, frame.code, frame.message))

            is ParsedFrame.Notification -> handleNotification(frame)
            is ParsedFrame.Request -> launchRequest(frame, scope, outboundFrames)
        }
    }

    private suspend fun launchRequest(
        frame: ParsedFrame.Request,
        scope: CoroutineScope,
        outboundFrames: Channel<String>,
    ) {
        val key = JsonRpcWire.requestIdKey(frame.id)
        lateinit var job: Job
        job =
            scope.launch(start = CoroutineStart.LAZY) {
                try {
                    val response =
                        try {
                            dispatchRequest(frame)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            JsonRpcWire.encodeError(
                                id = frame.id,
                                code = JsonRpcErrorCode.INTERNAL_ERROR,
                                message = "Internal server error",
                            )
                        }
                    outboundFrames.send(response)
                } finally {
                    withContext(NonCancellable + stateDispatcher) {
                        if (activeJobs[key] === job) {
                            activeJobs.remove(key)
                        }
                    }
                }
            }
        withContext(stateDispatcher) {
            activeJobs[key] = job
        }
        job.start()
        if (frame.method == "initialize") {
            job.join()
        }
    }

    private suspend fun handleNotification(notification: ParsedFrame.Notification) {
        if (notification.method == "notifications/cancelled") {
            val requestId = notification.params["requestId"] as? JsonPrimitive
            if (requestId != null && requestId !is JsonNull) {
                val key = JsonRpcWire.requestIdKey(requestId)
                val jobToCancel = withContext(stateDispatcher) { activeJobs.remove(key) }
                jobToCancel?.cancel()
            }
        }
    }

    private suspend fun dispatchRequest(request: ParsedFrame.Request): String {
        val isInit = withContext(stateDispatcher) { initialized }
        return if (!isInit && request.method != "initialize" && request.method != "ping") {
            JsonRpcWire.encodeError(
                id = request.id,
                code = JsonRpcErrorCode.INVALID_REQUEST,
                message = "Server not initialized",
            )
        } else {
            when (request.method) {
                "initialize" -> handleInitialize(request)
                "ping" -> JsonRpcWire.encodeResult(request.id, JsonObject(emptyMap()))
                "tools/list" -> handleToolsList(request)
                "tools/call" -> handleToolsCall(request)
                "resources/list" -> handleResourcesList(request)
                "resources/templates/list" -> handleResourceTemplatesList(request)
                "resources/read" -> handleResourcesRead(request)
                "logging/setLevel" -> handleLoggingSetLevel(request)
                else ->
                    JsonRpcWire.encodeError(
                        id = request.id,
                        code = JsonRpcErrorCode.METHOD_NOT_FOUND,
                        message = "Method not found: ${request.method}",
                    )
            }
        }
    }

    private suspend fun handleInitialize(request: ParsedFrame.Request): String {
        val requestedVersion =
            (request.params["protocolVersion"] as? JsonPrimitive)
                ?.takeIf { it.isString }
                ?.content
                ?: McpProtocolVersion.V_2025_06_18

        val negotiatedVersion =
            if (requestedVersion == McpProtocolVersion.V_2025_03_26) {
                McpProtocolVersion.V_2025_03_26
            } else {
                McpProtocolVersion.V_2025_06_18
            }

        withContext(stateDispatcher) { initialized = true }

        val result =
            buildJsonObject {
                put("protocolVersion", negotiatedVersion)
                put(
                    "capabilities",
                    buildJsonObject {
                        put("tools", buildJsonObject { put("listChanged", false) })
                        put(
                            "resources",
                            buildJsonObject {
                                put("subscribe", false)
                                put("listChanged", false)
                            },
                        )
                        put("logging", JsonObject(emptyMap()))
                    },
                )
                put(
                    "serverInfo",
                    buildJsonObject {
                        put("name", serverInfo.name)
                        put("version", serverInfo.version)
                    },
                )
            }
        return JsonRpcWire.encodeResult(request.id, result)
    }

    private fun handleToolsList(request: ParsedFrame.Request): String {
        val toolsArray =
            buildJsonArray {
                registry.listTools().forEach { tool ->
                    add(
                        buildJsonObject {
                            put("name", tool.name)
                            put("description", tool.description)
                            put("inputSchema", tool.inputSchema)
                            put(
                                "annotations",
                                buildJsonObject {
                                    put("readOnlyHint", tool.annotations.readOnlyHint)
                                    put("destructiveHint", tool.annotations.destructiveHint)
                                    put("idempotentHint", tool.annotations.idempotentHint)
                                },
                            )
                        },
                    )
                }
            }
        return JsonRpcWire.encodeResult(
            request.id,
            buildJsonObject { put("tools", toolsArray) },
        )
    }

    private suspend fun handleToolsCall(request: ParsedFrame.Request): String {
        val toolName = extractRequiredString(request.params, "name")
        val rawArgs = request.params["arguments"]
        val arguments = (rawArgs as? JsonObject) ?: JsonObject(emptyMap())
        val invalidArgs = rawArgs != null && rawArgs !is JsonObject
        val lookup = if (toolName.isNotEmpty() && !invalidArgs) registry.findTool(toolName) else ToolLookupResult.NotFound

        return when {
            toolName.isEmpty() ->
                JsonRpcWire.encodeError(
                    request.id,
                    JsonRpcErrorCode.INVALID_PARAMS,
                    "Missing required parameter 'name'",
                )

            invalidArgs ->
                JsonRpcWire.encodeError(
                    request.id,
                    JsonRpcErrorCode.INVALID_PARAMS,
                    "Parameter 'arguments' must be a JSON object",
                )

            lookup !is ToolLookupResult.Found ->
                JsonRpcWire.encodeError(
                    request.id,
                    JsonRpcErrorCode.INVALID_PARAMS,
                    "Unknown tool: $toolName",
                )

            else -> {
                val response =
                    backpressureController.submit(lookup.handler.definition.pool) {
                        lookup.handler.execute(arguments)
                    }
                encodeToolResponse(request.id, response)
            }
        }
    }

    private fun encodeToolResponse(
        id: JsonElement,
        response: AgentResponse,
    ): String =
        when (response) {
            is AgentResponse.ToolSuccess ->
                JsonRpcWire.encodeResult(
                    id,
                    buildJsonObject {
                        put("content", McpFrameCodec.encodeContentArray(response.content))
                        put("isError", false)
                    },
                )

            is AgentResponse.ToolFailure ->
                JsonRpcWire.encodeResult(
                    id,
                    buildJsonObject {
                        put(
                            "content",
                            buildJsonArray {
                                add(
                                    buildJsonObject {
                                        put("type", "text")
                                        put("text", response.message)
                                    },
                                )
                            },
                        )
                        put("isError", true)
                    },
                )

            is AgentResponse.ResourceSuccess,
            is AgentResponse.ResourceNotFound,
            ->
                JsonRpcWire.encodeError(
                    id,
                    JsonRpcErrorCode.INTERNAL_ERROR,
                    "Unexpected response type for tool call",
                )
        }

    private fun handleResourcesList(request: ParsedFrame.Request): String {
        val resourcesArray =
            buildJsonArray {
                registry.listResources().forEach { resource ->
                    add(
                        buildJsonObject {
                            put("uri", resource.uri)
                            put("name", resource.name)
                            put("description", resource.description)
                            put("mimeType", resource.mimeType)
                        },
                    )
                }
            }
        return JsonRpcWire.encodeResult(
            request.id,
            buildJsonObject { put("resources", resourcesArray) },
        )
    }

    private fun handleResourceTemplatesList(request: ParsedFrame.Request): String {
        val templatesArray =
            buildJsonArray {
                registry.listResourceTemplates().forEach { template ->
                    add(
                        buildJsonObject {
                            put("uriTemplate", template.uriTemplate)
                            put("name", template.name)
                            put("description", template.description)
                            put("mimeType", template.mimeType)
                        },
                    )
                }
            }
        return JsonRpcWire.encodeResult(
            request.id,
            buildJsonObject { put("resourceTemplates", templatesArray) },
        )
    }

    private suspend fun handleResourcesRead(request: ParsedFrame.Request): String {
        val uri = extractRequiredString(request.params, "uri")
        val lookup = if (uri.isNotEmpty()) registry.findResource(uri) else ResourceLookupResult.NotFound

        return when {
            uri.isEmpty() ->
                JsonRpcWire.encodeError(
                    request.id,
                    JsonRpcErrorCode.INVALID_PARAMS,
                    "Missing required parameter 'uri'",
                )

            lookup !is ResourceLookupResult.Found ->
                JsonRpcWire.encodeError(
                    request.id,
                    JsonRpcErrorCode.RESOURCE_NOT_FOUND,
                    "Resource not found: $uri",
                )

            else -> {
                val response =
                    backpressureController.submit(lookup.handler.pool) {
                        lookup.handler.read(uri)
                    }
                encodeResourceResponse(request.id, response)
            }
        }
    }

    private fun encodeResourceResponse(
        id: JsonElement,
        response: AgentResponse,
    ): String =
        when (response) {
            is AgentResponse.ResourceSuccess ->
                JsonRpcWire.encodeResult(
                    id,
                    buildJsonObject {
                        put("contents", McpFrameCodec.encodeResourceContents(response.contents))
                    },
                )

            is AgentResponse.ResourceNotFound ->
                JsonRpcWire.encodeError(id, JsonRpcErrorCode.RESOURCE_NOT_FOUND, response.message)

            is AgentResponse.ToolFailure ->
                JsonRpcWire.encodeError(id, JsonRpcErrorCode.INTERNAL_ERROR, response.message)

            is AgentResponse.ToolSuccess ->
                JsonRpcWire.encodeError(
                    id,
                    JsonRpcErrorCode.INTERNAL_ERROR,
                    "Unexpected response type for resource read",
                )
        }

    private suspend fun handleLoggingSetLevel(request: ParsedFrame.Request): String {
        val rawLevel = extractRequiredString(request.params, "level")
        val parsed = McpLogLevel.fromWireNameOrNull(rawLevel)
        return if (parsed == null) {
            JsonRpcWire.encodeError(
                request.id,
                JsonRpcErrorCode.INVALID_PARAMS,
                "Invalid log level: $rawLevel",
            )
        } else {
            withContext(stateDispatcher) { logLevel = parsed }
            JsonRpcWire.encodeResult(request.id, JsonObject(emptyMap()))
        }
    }

    private fun extractRequiredString(
        params: JsonObject,
        key: String,
    ): String {
        val primitive = params[key] as? JsonPrimitive
        return if (primitive != null && primitive.isString) {
            primitive.content.trim()
        } else {
            ""
        }
    }
}
