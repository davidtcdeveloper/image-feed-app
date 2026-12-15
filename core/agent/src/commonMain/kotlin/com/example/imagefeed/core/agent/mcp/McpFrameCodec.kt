package com.example.imagefeed.core.agent.mcp

import com.example.imagefeed.core.agent.contract.AgentContent
import com.example.imagefeed.core.agent.contract.AgentResourceContent
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal sealed interface ParsedFrame {
    data class Request(
        val id: JsonPrimitive,
        val method: String,
        val params: JsonObject,
    ) : ParsedFrame

    data class Notification(
        val method: String,
        val params: JsonObject,
    ) : ParsedFrame

    data class Error(
        val id: JsonElement,
        val code: Int,
        val message: String,
    ) : ParsedFrame
}

internal object McpFrameCodec {
    private sealed interface JsonParseResult {
        data class Success(
            val element: JsonElement,
        ) : JsonParseResult

        data object Failure : JsonParseResult
    }

    fun parseFrame(rawLine: String): ParsedFrame =
        when (val parsed = parseJson(rawLine)) {
            is JsonParseResult.Failure ->
                ParsedFrame.Error(JsonNull, JsonRpcErrorCode.PARSE_ERROR, "Parse error")

            is JsonParseResult.Success -> {
                val obj = parsed.element as? JsonObject
                if (obj == null) {
                    ParsedFrame.Error(JsonNull, JsonRpcErrorCode.INVALID_REQUEST, "Invalid Request")
                } else {
                    parseObjectFrame(obj)
                }
            }
        }

    private fun parseJson(rawLine: String): JsonParseResult =
        try {
            JsonParseResult.Success(JsonRpcWire.json.parseToJsonElement(rawLine))
        } catch (_: SerializationException) {
            JsonParseResult.Failure
        } catch (_: IllegalArgumentException) {
            JsonParseResult.Failure
        }

    private fun parseObjectFrame(obj: JsonObject): ParsedFrame {
        val idResult = parseRequestId(obj)
        val errorId = (idResult as? IdParseResult.Present)?.id ?: JsonNull
        val versionPrimitive = obj["jsonrpc"] as? JsonPrimitive
        val hasValidVersion =
            versionPrimitive != null &&
                versionPrimitive.isString &&
                versionPrimitive.content == "2.0"
        val method = extractMethod(obj)
        val rawParams = obj["params"]
        val paramsObj = rawParams as? JsonObject ?: JsonObject(emptyMap())

        return when {
            idResult is IdParseResult.Invalid ->
                ParsedFrame.Error(JsonNull, JsonRpcErrorCode.INVALID_REQUEST, "Invalid Request id")

            !hasValidVersion ->
                ParsedFrame.Error(errorId, JsonRpcErrorCode.INVALID_REQUEST, "Invalid jsonrpc version")

            method.isBlank() ->
                ParsedFrame.Error(errorId, JsonRpcErrorCode.INVALID_REQUEST, "Missing method")

            rawParams != null && rawParams !is JsonObject ->
                ParsedFrame.Error(errorId, JsonRpcErrorCode.INVALID_PARAMS, "Params must be a JSON object")

            idResult is IdParseResult.Absent ->
                ParsedFrame.Notification(method = method, params = paramsObj)

            idResult is IdParseResult.Present ->
                ParsedFrame.Request(
                    id = idResult.id,
                    method = method,
                    params = paramsObj,
                )

            else ->
                ParsedFrame.Error(JsonNull, JsonRpcErrorCode.INVALID_REQUEST, "Invalid Request")
        }
    }

    private sealed interface IdParseResult {
        data object Absent : IdParseResult

        data object Invalid : IdParseResult

        data class Present(
            val id: JsonPrimitive,
        ) : IdParseResult
    }

    private fun parseRequestId(obj: JsonObject): IdParseResult {
        if (!obj.containsKey("id")) return IdParseResult.Absent
        val primitive = obj["id"] as? JsonPrimitive
        val isBoolean =
            primitive != null &&
                !primitive.isString &&
                (primitive.content == "true" || primitive.content == "false")
        return if (primitive == null || primitive is JsonNull || isBoolean) {
            IdParseResult.Invalid
        } else {
            IdParseResult.Present(primitive)
        }
    }

    private fun extractMethod(obj: JsonObject): String {
        val methodPrimitive = obj["method"] as? JsonPrimitive
        return if (methodPrimitive != null && methodPrimitive.isString) {
            methodPrimitive.content
        } else {
            ""
        }
    }

    fun encodeContentArray(
        content: List<AgentContent>,
        includeResourceLinks: Boolean = true,
    ): JsonArray =
        buildJsonArray {
            content.forEach { item ->
                when (item) {
                    is AgentContent.StructuredText ->
                        add(
                            buildJsonObject {
                                put("type", "text")
                                put("text", item.text)
                            },
                        )

                    is AgentContent.InlineImage ->
                        add(
                            buildJsonObject {
                                put("type", "image")
                                put("data", item.base64Data)
                                put("mimeType", item.mimeType)
                            },
                        )

                    is AgentContent.ResourceLink ->
                        if (includeResourceLinks) {
                            add(
                                buildJsonObject {
                                    put("type", "resource_link")
                                    put("uri", item.uri)
                                    put("name", item.name)
                                    put("description", item.description)
                                    put("mimeType", item.mimeType)
                                },
                            )
                        }
                }
            }
        }

    fun encodeResourceContents(contents: List<AgentResourceContent>): JsonArray =
        buildJsonArray {
            contents.forEach { item ->
                add(
                    when (item) {
                        is AgentResourceContent.TextResource ->
                            buildJsonObject {
                                put("uri", item.uri)
                                put("mimeType", item.mimeType)
                                put("text", item.text)
                            }

                        is AgentResourceContent.BlobResource ->
                            buildJsonObject {
                                put("uri", item.uri)
                                put("mimeType", item.mimeType)
                                put("blob", item.base64Blob)
                            }
                    },
                )
            }
        }
}
