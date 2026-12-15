package com.example.imagefeed.agent

import com.example.imagefeed.core.agent.contract.AgentContent
import com.example.imagefeed.core.network.toAppError
import com.example.imagefeed.model.AppError
import com.example.imagefeed.model.Photo
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.cancel
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

internal sealed interface ImageFetchResult {
    data class Success(
        val base64Data: String,
        val mimeType: String,
        val byteCount: Int,
        val resolvedUrl: String,
    ) : ImageFetchResult

    data class Failure(
        val error: AppError,
        val message: String,
    ) : ImageFetchResult
}

@OptIn(
    ExperimentalCoroutinesApi::class,
    ExperimentalEncodingApi::class,
)
internal class ImageFetchPipeline(
    private val cdnClientProvider: () -> HttpClient,
    private val coordinatorDispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1),
    private val encodeDispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(2),
    private val fetchDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : AutoCloseable {
    private data class ImageRequestKey(
        val photoId: String,
        val widthPx: Int,
        val quality: Int,
    )

    private class InFlightEntry(
        val deferred: Deferred<ImageFetchResult>,
        var waiters: Int,
    )

    private sealed interface AcquireEntryResult {
        data object Closed : AcquireEntryResult

        data class Active(
            val entry: InFlightEntry,
        ) : AcquireEntryResult
    }

    private sealed interface CachedClient {
        data object Uninitialized : CachedClient

        data class Initialized(
            val client: HttpClient,
        ) : CachedClient
    }

    private val scopeJob = SupervisorJob()
    private val fetchScope = CoroutineScope(scopeJob + fetchDispatcher)
    private val inFlight = mutableMapOf<ImageRequestKey, InFlightEntry>()

    @Volatile
    private var isClosed: Boolean = false

    @Volatile
    private var cachedClient: CachedClient = CachedClient.Uninitialized

    internal val isCdnClientInitialized: Boolean
        get() = cachedClient is CachedClient.Initialized

    fun buildCdnImageUrl(
        photo: Photo,
        widthPx: Int,
        quality: Int,
    ): String =
        photo.urls.getFormattedUrl(
            targetWidthPx = widthPx,
            quality = quality,
            format = "jpg",
        )

    suspend fun fetchBase64Image(
        photo: Photo,
        widthPx: Int,
        quality: Int,
    ): ImageFetchResult {
        if (isClosed) {
            return closedPipelineFailure()
        }

        val key = ImageRequestKey(photoId = photo.id, widthPx = widthPx, quality = quality)
        val url = buildCdnImageUrl(photo = photo, widthPx = widthPx, quality = quality)

        val acquired =
            withContext(coordinatorDispatcher) {
                if (isClosed) {
                    AcquireEntryResult.Closed
                } else {
                    AcquireEntryResult.Active(acquireOrCreateEntry(key = key, url = url))
                }
            }

        return when (acquired) {
            is AcquireEntryResult.Closed -> closedPipelineFailure()
            is AcquireEntryResult.Active -> awaitWithRefCount(key = key, entry = acquired.entry)
        }
    }

    override fun close() {
        if (isClosed) return
        isClosed = true
        scopeJob.cancel()
        inFlight.clear()
        when (val state = cachedClient) {
            is CachedClient.Initialized -> state.client.close()
            is CachedClient.Uninitialized -> Unit
        }
    }

    private fun acquireOrCreateEntry(
        key: ImageRequestKey,
        url: String,
    ): InFlightEntry {
        val existing = inFlight[key]
        if (existing != null && !existing.deferred.isCancelled) {
            existing.waiters += 1
            return existing
        }

        lateinit var entry: InFlightEntry
        val deferred =
            fetchScope.async {
                try {
                    executeFetch(url = url)
                } finally {
                    withContext(NonCancellable + coordinatorDispatcher) {
                        if (inFlight[key] === entry) {
                            inFlight.remove(key)
                        }
                    }
                }
            }
        entry = InFlightEntry(deferred = deferred, waiters = 1)
        inFlight[key] = entry
        return entry
    }

    private suspend fun awaitWithRefCount(
        key: ImageRequestKey,
        entry: InFlightEntry,
    ): ImageFetchResult =
        try {
            entry.deferred.await()
        } finally {
            withContext(NonCancellable + coordinatorDispatcher) {
                entry.waiters -= 1
                if (entry.waiters <= 0 && !entry.deferred.isCompleted) {
                    if (inFlight[key] === entry) {
                        inFlight.remove(key)
                    }
                    entry.deferred.cancel()
                }
            }
        }

    private suspend fun getOrCreateClient(): HttpClient =
        withContext(coordinatorDispatcher) {
            if (isClosed) {
                throw CancellationException("Image fetch pipeline is closed.")
            }
            when (val state = cachedClient) {
                is CachedClient.Initialized -> state.client
                is CachedClient.Uninitialized -> {
                    val created = cdnClientProvider()
                    if (isClosed) {
                        created.close()
                        throw CancellationException("Image fetch pipeline is closed.")
                    }
                    cachedClient = CachedClient.Initialized(created)
                    created
                }
            }
        }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun executeFetch(url: String): ImageFetchResult =
        try {
            val client = getOrCreateClient()
            val response = client.get(url)
            val status = response.status.value
            if (!response.status.isSuccess()) {
                val appError = if (status == HTTP_NOT_FOUND) AppError.NotFound else AppError.Server(status)
                ImageFetchResult.Failure(
                    error = appError,
                    message = "Image CDN returned HTTP $status.",
                )
            } else {
                validateAndEncodeResponse(url = url, response = response)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            ImageFetchResult.Failure(
                error = t.toAppError(),
                message = t.message.orEmpty().ifBlank { "Failed to fetch image from CDN." },
            )
        }

    private suspend fun validateAndEncodeResponse(
        url: String,
        response: HttpResponse,
    ): ImageFetchResult {
        val contentType = response.contentType()
        val contentLength = response.headers[HttpHeaders.ContentLength]?.toLongOrNull()
        return when {
            contentType == null || !contentType.match(ContentType.Image.Any) ->
                ImageFetchResult.Failure(
                    error = AppError.Unknown("Unsupported content type: $contentType"),
                    message = "Image CDN returned non-image Content-Type: ${contentType ?: "missing"}.",
                )

            contentLength != null && contentLength > MAX_IMAGE_BYTES ->
                ImageFetchResult.Failure(
                    error = AppError.Unknown("Image exceeds max size"),
                    message = "Image payload ($contentLength bytes) exceeds $MAX_IMAGE_BYTES byte limit.",
                )

            else -> streamAndEncode(url = url, contentType = contentType, response = response)
        }
    }

    private suspend fun streamAndEncode(
        url: String,
        contentType: ContentType,
        response: HttpResponse,
    ): ImageFetchResult {
        val channel = response.bodyAsChannel()
        return when (val readResult = readBoundedBytes(channel, MAX_IMAGE_BYTES)) {
            is BoundedReadResult.ExceededLimit ->
                ImageFetchResult.Failure(
                    error = AppError.Unknown("Image exceeds max size"),
                    message = "Image payload exceeds $MAX_IMAGE_BYTES byte limit.",
                )

            is BoundedReadResult.Success -> {
                val base64 = withContext(encodeDispatcher) { Base64.encode(readResult.bytes) }
                val mimeType = "${contentType.contentType}/${contentType.contentSubtype}"
                ImageFetchResult.Success(
                    base64Data = base64,
                    mimeType = mimeType.ifBlank { AgentContent.DEFAULT_IMAGE_MIME_TYPE },
                    byteCount = readResult.bytes.size,
                    resolvedUrl = url,
                )
            }
        }
    }

    private fun closedPipelineFailure(): ImageFetchResult.Failure =
        ImageFetchResult.Failure(
            error = AppError.Unknown("Pipeline closed"),
            message = "Image fetch pipeline is closed.",
        )

    companion object {
        const val MAX_IMAGE_BYTES: Int = 2 * 1024 * 1024
        private const val HTTP_NOT_FOUND: Int = 404
    }
}

private const val STREAM_CHUNK_BYTES: Int = 16 * 1024

private sealed interface BoundedReadResult {
    data class Success(
        val bytes: ByteArray,
    ) : BoundedReadResult

    data object ExceededLimit : BoundedReadResult
}

private suspend fun readBoundedBytes(
    channel: ByteReadChannel,
    maxBytes: Int,
): BoundedReadResult {
    val chunkBuffer = ByteArray(STREAM_CHUNK_BYTES)
    val chunks = mutableListOf<ByteArray>()
    var totalRead = 0
    val maxReadLimit = maxBytes + 1
    var eof = false

    while (totalRead < maxReadLimit && !eof) {
        val remaining = maxReadLimit - totalRead
        val toRead = minOf(STREAM_CHUNK_BYTES, remaining)
        val bytesRead = channel.readAvailable(chunkBuffer, 0, toRead)
        when {
            bytesRead == -1 -> eof = true
            bytesRead > 0 -> {
                totalRead += bytesRead
                if (totalRead > maxBytes) {
                    channel.cancel()
                    return BoundedReadResult.ExceededLimit
                }
                chunks.add(chunkBuffer.copyOf(bytesRead))
            }
        }
    }

    val combined = ByteArray(totalRead)
    var offset = 0
    for (chunk in chunks) {
        chunk.copyInto(combined, destinationOffset = offset)
        offset += chunk.size
    }
    return BoundedReadResult.Success(combined)
}
