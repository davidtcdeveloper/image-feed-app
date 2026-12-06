package com.example.imagefeed.android

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PhotoDetailActivityUriTest {
    @Test
    fun validImageFeedPhotoUriExtractsPhotoId() {
        assertEquals(
            "abc123",
            extractDetachedPhotoId(
                scheme = "imagefeed",
                host = "photo",
                pathSegments = listOf("abc123"),
            ),
        )
    }

    @Test
    fun invalidSchemeHostOrPathSegmentsReturnNull() {
        assertNull(extractDetachedPhotoId(scheme = null, host = "photo", pathSegments = listOf("abc123")))
        assertNull(extractDetachedPhotoId(scheme = "https", host = "photo", pathSegments = listOf("abc123")))
        assertNull(extractDetachedPhotoId(scheme = "imagefeed", host = null, pathSegments = listOf("abc123")))
        assertNull(extractDetachedPhotoId(scheme = "imagefeed", host = "user", pathSegments = listOf("abc123")))
        assertNull(extractDetachedPhotoId(scheme = "imagefeed", host = "photo", pathSegments = emptyList()))
        assertNull(extractDetachedPhotoId(scheme = "imagefeed", host = "photo", pathSegments = listOf("")))
        assertNull(extractDetachedPhotoId(scheme = "imagefeed", host = "photo", pathSegments = listOf("   ")))
        assertNull(extractDetachedPhotoId(scheme = "imagefeed", host = "photo", pathSegments = listOf("abc", "extra")))
    }
}
