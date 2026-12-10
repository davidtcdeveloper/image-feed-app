package com.example.imagefeed.core.agent.contract

import com.example.imagefeed.model.AppError
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

enum class BackpressurePool {
    METADATA,
    IMAGE_FETCH,
    LOCAL_FAVORITES,
}

@Serializable
data class AgentToolAnnotations(
    val readOnlyHint: Boolean = true,
    val destructiveHint: Boolean = false,
    val idempotentHint: Boolean = true,
)

data class AgentToolDefinition(
    val name: String,
    val description: String,
    val inputSchema: JsonObject,
    val annotations: AgentToolAnnotations = AgentToolAnnotations(),
    val pool: BackpressurePool = BackpressurePool.METADATA,
)

data class AgentResourceDefinition(
    val uri: String,
    val name: String,
    val description: String,
    val mimeType: String,
    val pool: BackpressurePool = BackpressurePool.METADATA,
)

data class AgentResourceTemplate(
    val uriTemplate: String,
    val name: String,
    val description: String,
    val mimeType: String,
    val pool: BackpressurePool = BackpressurePool.METADATA,
)

sealed interface AgentContent {
    data class StructuredText(
        val text: String,
    ) : AgentContent

    data class InlineImage(
        val base64Data: String,
        val mimeType: String = DEFAULT_IMAGE_MIME_TYPE,
    ) : AgentContent

    data class ResourceLink(
        val uri: String,
        val name: String,
        val description: String = "",
        val mimeType: String = DEFAULT_IMAGE_MIME_TYPE,
    ) : AgentContent

    companion object {
        const val DEFAULT_IMAGE_MIME_TYPE: String = "image/jpeg"
    }
}

sealed interface AgentResourceContent {
    val uri: String
    val mimeType: String

    data class TextResource(
        override val uri: String,
        override val mimeType: String,
        val text: String,
    ) : AgentResourceContent

    data class BlobResource(
        override val uri: String,
        override val mimeType: String,
        val base64Blob: String,
    ) : AgentResourceContent
}

sealed interface AgentRequest {
    data class ToolCall(
        val name: String,
        val arguments: JsonObject = JsonObject(emptyMap()),
    ) : AgentRequest

    data class ResourceRead(
        val uri: String,
    ) : AgentRequest
}

sealed interface AgentResponse {
    data class ToolSuccess(
        val content: List<AgentContent>,
    ) : AgentResponse

    data class ToolFailure(
        val message: String,
        val errorCode: String = DEFAULT_ERROR_CODE,
        val triggersRateLimitCooldown: Boolean = false,
    ) : AgentResponse

    data class ResourceSuccess(
        val contents: List<AgentResourceContent>,
    ) : AgentResponse

    data class ResourceNotFound(
        val uri: String,
        val message: String,
    ) : AgentResponse

    companion object {
        const val DEFAULT_ERROR_CODE: String = "TOOL_ERROR"
        const val HTTP_FORBIDDEN: Int = 403
        const val HTTP_TOO_MANY_REQUESTS: Int = 429

        fun fromAppError(error: AppError): ToolFailure =
            when (error) {
                is AppError.Network ->
                    ToolFailure(
                        message = "Network error while contacting upstream service.",
                        errorCode = "NETWORK_ERROR",
                    )

                is AppError.Timeout ->
                    ToolFailure(
                        message = "Request timed out while contacting upstream service.",
                        errorCode = "TIMEOUT",
                    )

                is AppError.NotFound ->
                    ToolFailure(
                        message = "Requested resource was not found.",
                        errorCode = "NOT_FOUND",
                    )

                is AppError.Server -> {
                    val isRateLimited =
                        error.code == HTTP_TOO_MANY_REQUESTS || error.code == HTTP_FORBIDDEN
                    val msg =
                        if (isRateLimited) {
                            "Upstream rate limit reached (HTTP ${error.code}). Please retry later."
                        } else {
                            "Upstream server error (HTTP ${error.code})."
                        }
                    ToolFailure(
                        message = msg,
                        errorCode = "SERVER_${error.code}",
                        triggersRateLimitCooldown = isRateLimited,
                    )
                }

                is AppError.Unknown ->
                    ToolFailure(
                        message = error.rawMessage.orEmpty().ifBlank { "Unknown upstream error." },
                        errorCode = "UNKNOWN",
                    )
            }
    }
}
