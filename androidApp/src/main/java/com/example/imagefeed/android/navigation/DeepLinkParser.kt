package com.example.imagefeed.android.navigation

import android.content.Intent
import android.net.Uri

object DeepLinkParser {
    private const val EXPECTED_SCHEME = "imagefeed"
    private const val EXPECTED_HOST = "photo"
    private val PHOTO_ID_REGEX = Regex("^[A-Za-z0-9_-]{1,64}$")

    fun parsePhotoId(
        scheme: String?,
        host: String?,
        pathSegments: List<String>,
    ): String? {
        val isValidTarget =
            scheme.equals(EXPECTED_SCHEME, ignoreCase = true) &&
                host.equals(EXPECTED_HOST, ignoreCase = true) &&
                pathSegments.size == 1
        return if (isValidTarget) {
            pathSegments.first().takeIf { PHOTO_ID_REGEX.matches(it) }
        } else {
            null
        }
    }

    fun parsePhotoId(uri: Uri?): String? =
        if (uri != null) {
            parsePhotoIdFromEncodedPath(
                scheme = uri.scheme,
                host = uri.host,
                encodedPath = uri.encodedPath,
                isOpaque = uri.isOpaque,
            )
        } else {
            null
        }

    internal fun parsePhotoIdFromEncodedPath(
        scheme: String?,
        host: String?,
        encodedPath: String?,
        isOpaque: Boolean = false,
    ): String? {
        val segment =
            encodedPath
                ?.takeIf { !isOpaque && it.startsWith("/") }
                ?.drop(1)
                ?.takeIf { it.isNotEmpty() && '/' !in it }
        return segment?.let {
            parsePhotoId(
                scheme = scheme,
                host = host,
                pathSegments = listOf(it),
            )
        }
    }

    fun parsePhotoId(intent: Intent?): String? {
        val isViewIntent = intent != null && (intent.action == null || intent.action == Intent.ACTION_VIEW)
        return if (isViewIntent) {
            parsePhotoId(intent.data)
        } else {
            null
        }
    }
}
