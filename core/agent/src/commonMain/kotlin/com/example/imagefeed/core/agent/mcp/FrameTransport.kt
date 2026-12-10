package com.example.imagefeed.core.agent.mcp

import kotlinx.coroutines.flow.Flow

interface FrameTransport {
    fun receiveFrames(): Flow<String>

    suspend fun sendFrame(line: String)
}
