package com.example.imagefeed.core.database

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppleDatabasePathTest {
    @OptIn(ExperimentalForeignApi::class)
    @Test
    fun `appleDatabasePath honors non-blank IMAGEFEED_DATA_DIR override`() {
        val uniqueId = NSUUID().UUIDString
        val tempRoot = NSTemporaryDirectory().trimEnd('/') + "/imagefeed_db_path_test_$uniqueId"
        val testBundleId = "com.example.imagefeed.test.$uniqueId"
        val fileManager = NSFileManager.defaultManager

        try {
            val resolved = appleDatabasePath(bundleId = testBundleId, dataDirOverride = "$tempRoot/")
            val expected = "$tempRoot/Library/Application Support/$testBundleId/$FAVORITES_DB_NAME"

            assertEquals(expected, resolved)
            assertTrue(fileManager.fileExistsAtPath("$tempRoot/Library/Application Support/$testBundleId"))
        } finally {
            fileManager.removeItemAtPath(tempRoot, error = null)
        }
    }

    @OptIn(ExperimentalForeignApi::class)
    @Test
    fun `appleDatabasePath falls back to Application Support when override is blank`() {
        val testBundleId = "com.example.imagefeed.test.${NSUUID().UUIDString}"
        val fileManager = NSFileManager.defaultManager
        val resolved = appleDatabasePath(bundleId = testBundleId, dataDirOverride = "   ")
        val createdDir = resolved.removeSuffix("/$FAVORITES_DB_NAME")

        try {
            assertTrue(resolved.endsWith("/$testBundleId/$FAVORITES_DB_NAME"))
            assertTrue(fileManager.fileExistsAtPath(createdDir))
        } finally {
            fileManager.removeItemAtPath(createdDir, error = null)
        }
    }
}
