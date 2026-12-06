package com.example.imagefeed.android

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.example.imagefeed.android.features.details.PHOTO_DETAILS_INSPECT_ORB_TAG
import com.example.imagefeed.android.preview.CorePreviewFixtures
import com.example.imagefeed.di.MetroHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class PhotoDetailIntentTest {
    @get:Rule
    val composeTestRule = createEmptyComposeRule()

    @Test
    fun buildDetachPhotoIntentSetsExpectedUriTargetAndDeduplicationFlags() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val intent = buildDetachPhotoIntent(context = context, photoId = "photo-42")

        assertEquals(PhotoDetailActivity::class.java.name, intent.component?.className)
        assertEquals("imagefeed://photo/photo-42", intent.dataString)
        assertEquals("photo-42", extractDetachedPhotoId(intent))

        val expectedFlags =
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or
                Intent.FLAG_ACTIVITY_NEW_DOCUMENT or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        assertTrue((intent.flags and expectedFlags) == expectedFlags)
    }

    @Test
    fun extractDetachedPhotoIdRejectsMalformedUris() {
        assertNull(extractDetachedPhotoId(intent = null))
        assertNull(extractDetachedPhotoId(Intent()))
        assertNull(extractDetachedPhotoId(Uri.parse("https://photo/abc")))
        assertNull(extractDetachedPhotoId(Uri.parse("imagefeed://other/abc")))
        assertNull(extractDetachedPhotoId(Uri.parse("imagefeed://photo")))
        assertNull(extractDetachedPhotoId(Uri.parse("imagefeed://photo/abc/extra")))
        assertNull(extractDetachedPhotoId(Uri.parse("imagefeed://photo/%20")))
    }

    @Test
    fun invalidLaunchUriFinishesPhotoDetailActivityGracefully() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val invalidIntent =
            Intent(context, PhotoDetailActivity::class.java).apply {
                data = Uri.parse("https://photo/abc")
            }

        ActivityScenario.launch<PhotoDetailActivity>(invalidIntent).use { scenario ->
            assertEquals(Lifecycle.State.DESTROYED, scenario.state)
        }
    }

    @Test
    fun validLaunchUriResumesAndSurvivesRecreation() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val validIntent = buildDetachPhotoIntent(context = context, photoId = "photo-42")

        ActivityScenario.launch<PhotoDetailActivity>(validIntent).use { scenario ->
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
            scenario.recreate()
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        }
    }

    @Test
    fun onNewIntentResetsPushedBackStackEvenAfterActivityRecreation() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val firstPhoto =
            CorePreviewFixtures.samplePhoto.copy(
                id = "photo-intent-1",
                location = null,
            )
        val secondPhoto =
            CorePreviewFixtures.samplePhoto2.copy(
                id = "photo-intent-2",
                location = null,
            )
        MetroHelper.seedPhotoPreview(firstPhoto)
        MetroHelper.seedPhotoPreview(secondPhoto)

        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val initialIntent =
            Intent(context, PhotoDetailActivity::class.java).apply {
                data = buildDetachPhotoIntent(context = context, photoId = firstPhoto.id).data
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        val initialActivity = instrumentation.startActivitySync(initialIntent) as PhotoDetailActivity
        val activeActivityRef = AtomicReference(initialActivity)
        val recreatedLatch = CountDownLatch(1)
        val lifecycleCallback =
            ActivityLifecycleCallback { activity, stage ->
                if (activity is PhotoDetailActivity && activity !== initialActivity && stage == Stage.RESUMED) {
                    activeActivityRef.set(activity)
                    recreatedLatch.countDown()
                }
            }
        ActivityLifecycleMonitorRegistry.getInstance().addLifecycleCallback(lifecycleCallback)
        try {
            composeTestRule.waitForIdle()
            expandInspectorSheetIfPresent()
            composeTestRule
                .onAllNodesWithText("@${firstPhoto.user.username}")
                .onFirst()
                .assertIsDisplayed()
                .performClick()
            composeTestRule.waitForIdle()

            // Pushed UserProfile onto the detached backstack; inspect orb is no longer present.
            composeTestRule.waitUntil(timeoutMillis = 5_000) {
                composeTestRule
                    .onAllNodes(hasTestTag(PHOTO_DETAILS_INSPECT_ORB_TAG))
                    .fetchSemanticsNodes()
                    .isEmpty()
            }

            // Recreate Activity; backstack and resetSeq state should survive.
            instrumentation.runOnMainSync { initialActivity.recreate() }
            assertTrue("Recreated PhotoDetailActivity did not resume", recreatedLatch.await(10, TimeUnit.SECONDS))
            composeTestRule.waitForIdle()
            composeTestRule.onNode(hasTestTag(PHOTO_DETAILS_INSPECT_ORB_TAG)).assertDoesNotExist()

            // Malformed onNewIntent should be ignored without crashing or finishing.
            val malformedIntent =
                Intent(context, PhotoDetailActivity::class.java).apply {
                    data = Uri.parse("https://photo/invalid")
                }
            instrumentation.runOnMainSync {
                instrumentation.callActivityOnNewIntent(activeActivityRef.get(), malformedIntent)
            }
            composeTestRule.waitForIdle()
            composeTestRule.onNode(hasTestTag(PHOTO_DETAILS_INSPECT_ORB_TAG)).assertDoesNotExist()

            // Valid onNewIntent with the SAME photoId should still pop the pushed UserProfile back to root PhotoDetails.
            val samePhotoIntent = buildDetachPhotoIntent(context = context, photoId = firstPhoto.id)
            instrumentation.runOnMainSync {
                instrumentation.callActivityOnNewIntent(activeActivityRef.get(), samePhotoIntent)
            }
            composeTestRule.waitForIdle()
            composeTestRule.onNode(hasTestTag(PHOTO_DETAILS_INSPECT_ORB_TAG)).assertIsDisplayed()

            // Push UserProfile again, then verify valid onNewIntent with a different photoId switches root.
            expandInspectorSheetIfPresent()
            composeTestRule
                .onAllNodesWithText("@${firstPhoto.user.username}")
                .onFirst()
                .assertIsDisplayed()
                .performClick()
            composeTestRule.waitForIdle()
            composeTestRule.waitUntil(timeoutMillis = 5_000) {
                composeTestRule
                    .onAllNodes(hasTestTag(PHOTO_DETAILS_INSPECT_ORB_TAG))
                    .fetchSemanticsNodes()
                    .isEmpty()
            }

            val nextIntent = buildDetachPhotoIntent(context = context, photoId = secondPhoto.id)
            instrumentation.runOnMainSync {
                instrumentation.callActivityOnNewIntent(activeActivityRef.get(), nextIntent)
            }
            composeTestRule.waitForIdle()

            composeTestRule.onNode(hasTestTag(PHOTO_DETAILS_INSPECT_ORB_TAG)).assertIsDisplayed()
            composeTestRule
                .onAllNodesWithText(secondPhoto.user.name)
                .onFirst()
                .assertIsDisplayed()
        } finally {
            ActivityLifecycleMonitorRegistry.getInstance().removeLifecycleCallback(lifecycleCallback)
            instrumentation.runOnMainSync {
                val current = activeActivityRef.get()
                if (!current.isFinishing && !current.isDestroyed) {
                    current.finish()
                }
            }
        }
    }

    private fun expandInspectorSheetIfPresent() {
        val expandMatcher = SemanticsMatcher.keyIsDefined(SemanticsActions.Expand)
        if (composeTestRule.onAllNodes(expandMatcher).fetchSemanticsNodes().isNotEmpty()) {
            composeTestRule.onAllNodes(expandMatcher).onFirst().performSemanticsAction(SemanticsActions.Expand)
            composeTestRule.waitForIdle()
        }
    }
}
