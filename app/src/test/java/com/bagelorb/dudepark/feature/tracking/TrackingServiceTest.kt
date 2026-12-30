package com.bagelorb.dudepark.feature.tracking

import android.Manifest
import android.app.ActivityManager
import android.app.ActivityManager.RunningAppProcessInfo
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.ComponentName
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.os.Looper
import android.os.Process
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.backup.BackupKind
import com.bagelorb.dudepark.core.backup.BackupRefresher
import com.bagelorb.dudepark.core.backup.DatabaseBackup
import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.testing.FakeActivityUpdates
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeLocationPrerequisites
import com.bagelorb.dudepark.core.testing.FakeLocationSource
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.testParkPinKeeper
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import kotlin.time.TimeSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** An application that offers the service only what [TrackingHost] promises, over fakes. */
class FakeHostApplication :
    Application(),
    TrackingHost {
    override val trackingState = TrackingState()
    override val trackingSwitch by lazy { TrackingSwitch.of(this) }

    /** Completed unless a test holds up the end of a recording with it. */
    var mayFinish = CompletableDeferred(Unit)

    /** Completed unless a test holds up the saving of a loc with it. */
    var maySave = CompletableDeferred(Unit)
    val isSaving = CompletableDeferred<Unit>()
    val source = FakeLocationSource()

    /** Completed unless a test has the app about to restart. */
    var restart = CompletableDeferred(Unit)
    override suspend fun outlastRestart() = restart.await()
    private val repository = object : LocRepository by FakeLocRepository() {
        override suspend fun save(loc: Loc) {
            isSaving.complete(Unit)
            maySave.await()
        }
    }
    val phone = FakeLocationPrerequisites(backgroundLocation = true)
    private val settings = testSettingsRepository()
    override val blindWatch = BlindWatch(trackingState, phone, MutableStateFlow(false), settings, TimeSource.Monotonic)
    override val locationRecorder by lazy {
        val backup = object : DatabaseBackup {
            override suspend fun backUp(kind: BackupKind): Boolean {
                mayFinish.await()
                return true
            }
        }
        val refresher = BackupRefresher(backup, TestClock(), settings, null) { _, _ -> }
        LocationRecorder(
            source, repository, trackingState, FakeActivityUpdates(), testParkPinKeeper(settings = settings), refresher, settings, { _, _ -> },
        )
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = FakeHostApplication::class)
@Category(TestKind.Android::class)
class TrackingServiceTest {
    private val host = ApplicationProvider.getApplicationContext<FakeHostApplication>()
    private val service = Robolectric.buildService(TrackingService::class.java).create().get()
    private val notifications = host.getSystemService(NotificationManager::class.java)
    private val start = Intent(host, TrackingService::class.java)
    private val stop = Intent(host, TrackingService::class.java).setAction("com.bagelorb.dudepark.action.STOP_TRACKING")

    @Before
    fun allowLocation() = shadowOf(host).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)

    @Test
    fun stopOnAFreshInstanceEntersAndLeavesTheForeground() {
        service.onStartCommand(stop, 0, 1)

        // The removal drops the notification itself, but the id shows that the service entered the foreground.
        assertNotEquals(0, shadowOf(service).lastForegroundNotificationId)
        assertTrue(shadowOf(service).isForegroundStopped)
        assertTrue(shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun aRefusedForegroundStartReportsPermissionRevoked() {
        shadowOf(service).setThrowInStartForeground(SecurityException("revoked"))

        service.onStartCommand(Intent(host, TrackingService::class.java), 0, 1)

        assertEquals(TrackingFailure.PermissionRevoked, host.trackingState.failure.value)
        assertTrue(shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun tappingTheNotificationLaunchesTheAppAsItsIconDoes() {
        service.onStartCommand(Intent(host, TrackingService::class.java), 0, 1)

        val opened = shadowOf(shadowOf(service).lastForegroundNotification.contentIntent).savedIntent
        assertEquals(Intent.ACTION_MAIN, opened.action)
        assertTrue(opened.categories.contains(Intent.CATEGORY_LAUNCHER))
        assertEquals("com.bagelorb.dudepark.app.MainActivity", opened.component?.className)
        assertNull(opened.`package`)
        assertNull(host.trackingState.failure.value)
        service.onDestroy()
    }

    @Test
    fun withoutALauncherActivityTheNotificationHasNoTapAction() {
        val activity = ComponentName(host.packageName, "com.bagelorb.dudepark.app.MainActivity")
        shadowOf(host.packageManager).clearIntentFilterForActivity(activity)

        service.onStartCommand(Intent(host, TrackingService::class.java), 0, 1)

        assertNull(shadowOf(service).lastForegroundNotification.contentIntent)
        service.onDestroy()
    }

    @Test
    fun whileTrackingAndroidMayRecreateTheService() {
        assertEquals(Service.START_STICKY, service.onStartCommand(start, 0, 1))
        service.onDestroy()
    }

    @Test
    fun afterStopAndroidMayNotRecreateTheService() {
        service.onStartCommand(start, 0, 1)

        assertEquals(Service.START_NOT_STICKY, service.onStartCommand(stop, 0, 2))
        service.onDestroy()
    }

    @Test
    fun aServiceRecreatedWithoutAnIntentTracksAgain() {
        host.trackingSwitch.isOn = true
        assertEquals(Service.START_STICKY, service.onStartCommand(null, 0, 1))

        assertNotEquals(0, shadowOf(service).lastForegroundNotificationId)
        runBlocking { withTimeout(10_000) { host.trackingState.isTracking.first { it } } }
        service.onDestroy()
    }

    // Android recreates the service this way, without onStartCommand, when the app was swiped from the recents around its end.
    @Test
    fun aServiceRecreatedOnlyToHearThatTheAppWasSwipedAwayTracksAgain() {
        host.trackingSwitch.isOn = true
        service.onTaskRemoved(null)

        assertNotEquals(0, shadowOf(service).lastForegroundNotificationId)
        runBlocking { withTimeout(10_000) { host.trackingState.isTracking.first { it } } }
        service.onDestroy()
    }

    @Test
    fun swipingTheAppFromTheRecentsLeavesTrackingOn() {
        service.onStartCommand(start, 0, 1)
        runBlocking { withTimeout(10_000) { host.trackingState.isTracking.first { it } } }

        service.onTaskRemoved(null)

        assertTrue(host.trackingState.isTracking.value)
        assertFalse(shadowOf(service).isStoppedBySelf)
        service.onDestroy()
    }

    @Test
    fun aResumeRefusedBecauseLocationWasRevokedSaysSo() {
        shadowOf(host).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        shadowOf(service).setThrowInStartForeground(SecurityException("revoked"))

        host.trackingSwitch.isOn = true
        service.onStartCommand(null, 0, 1)

        assertEquals(TrackingFailure.PermissionRevoked, host.trackingState.failure.value)
        val text = shadowOf(shadowOf(notifications).allNotifications.single()).contentText
        assertEquals(host.getString(R.string.home_failure_permission_revoked), text)
    }

    @Test
    fun aRefusedResumeIsReportedWithANotification() {
        shadowOf(service).setThrowInStartForeground(SecurityException("not from the background"))

        host.trackingSwitch.isOn = true
        assertEquals(Service.START_NOT_STICKY, service.onStartCommand(null, 0, 1))

        assertEquals(TrackingFailure.NotResumed, host.trackingState.failure.value)
        assertTrue(shadowOf(service).isStoppedBySelf)
        val notification = shadowOf(notifications).allNotifications.single()
        assertEquals("Tracking has stopped", shadowOf(notification).contentTitle)
    }

    @Test
    fun startingAgainRemovesTheNotificationOfARefusedResume() {
        shadowOf(service).setThrowInStartForeground(SecurityException("not from the background"))
        host.trackingSwitch.isOn = true
        service.onStartCommand(null, 0, 1)
        shadowOf(service).setThrowInStartForeground(null)

        service.onStartCommand(start, 0, 2)

        assertEquals(listOf("Dude Park is tracking your location"), shownTitles())
        service.onDestroy()
    }

    @Test
    fun aSwipedAwayNotificationComesBackWhileTracking() {
        service.onStartCommand(start, 0, 1)
        val swiped = shadowOf(shadowOf(service).lastForegroundNotification.deleteIntent).savedIntent
        notifications.cancelAll()

        assertEquals(Service.START_STICKY, service.onStartCommand(swiped, 0, 2))

        assertEquals(listOf("Dude Park is tracking your location"), shownTitles())
        service.onDestroy()
    }

    @Test
    fun swipingTheAppAwayAfterARefusedResumeKeepsTheReport() {
        shadowOf(service).setThrowInStartForeground(SecurityException("not from the background"))
        host.trackingSwitch.isOn = true
        service.onStartCommand(null, 0, 1)
        shadowOf(service).setThrowInStartForeground(null)

        service.onTaskRemoved(null)

        assertEquals(TrackingFailure.NotResumed, host.trackingState.failure.value)
        assertEquals(listOf("Tracking has stopped"), shownTitles())
        service.onDestroy()
    }

    @Test
    fun swipingTheAppAwayAfterStopOnAFreshInstanceDoesNotStartTracking() {
        service.onStartCommand(stop, 0, 1)
        notifications.cancelAll()

        service.onTaskRemoved(null)

        assertEquals(emptyList<String>(), shownTitles())
        service.onDestroy()
    }

    @Test
    fun aSwipeQueuedBehindStopDoesNotBringTheNotificationBack() {
        service.onStartCommand(start, 0, 1)
        val swiped = shadowOf(shadowOf(service).lastForegroundNotification.deleteIntent).savedIntent
        service.onStartCommand(stop, 0, 2)
        notifications.cancelAll()

        assertEquals(Service.START_NOT_STICKY, service.onStartCommand(swiped, 0, 3))

        assertEquals(emptyList<String>(), shownTitles())
        service.onDestroy()
    }

    @Test
    fun aSwipeThatArrivesAfterStopDoesNotStartTracking() {
        service.onStartCommand(start, 0, 1)
        val swiped = shadowOf(shadowOf(service).lastForegroundNotification.deleteIntent).savedIntent
        service.onDestroy()
        notifications.cancelAll()
        val fresh = Robolectric.buildService(TrackingService::class.java).create().get()

        assertEquals(Service.START_NOT_STICKY, fresh.onStartCommand(swiped, 0, 1))

        assertTrue(shadowOf(fresh).isStoppedBySelf)
        assertEquals(emptyList<String>(), shownTitles())
    }

    @Test
    fun afterStopTheServiceLivesUntilTheRecordingHasFinished() {
        service.onStartCommand(start, 0, 1)
        awaitTracking(true)
        host.mayFinish = CompletableDeferred()

        service.onStartCommand(stop, 0, 2)
        awaitTracking(false)
        assertTrue("the notification is gone at once", shadowOf(service).isForegroundStopped)
        assertFalse(stopsItself(withinMillis = 300))
        host.mayFinish.complete(Unit)

        assertTrue(stopsItself(withinMillis = 10_000))
        service.onDestroy()
    }

    @Test
    fun startingWhileTheStoppedRecordingFinishesTracksOn() {
        service.onStartCommand(start, 0, 1)
        awaitTracking(true)
        host.mayFinish = CompletableDeferred()
        service.onStartCommand(stop, 0, 2)
        awaitTracking(false)

        assertEquals(Service.START_STICKY, service.onStartCommand(start, 0, 3))
        awaitTracking(true)
        host.mayFinish.complete(Unit)

        assertFalse(stopsItself(withinMillis = 300))
        assertTrue(host.trackingState.isTracking.value)
        service.onDestroy()
    }

    @Test
    fun aSecondStopStillWaitsForTheFirstRecordingToSave() {
        service.onStartCommand(start, 0, 1)
        awaitTracking(true)
        awaitListeners(1)
        holdUpTheNextSave()
        service.onStartCommand(stop, 0, 2)
        service.onStartCommand(start, 0, 3)

        service.onStartCommand(stop, 0, 4)

        assertFalse(stopsItself(withinMillis = 300))
        host.maySave.complete(Unit)
        assertTrue(stopsItself(withinMillis = 10_000))
        service.onDestroy()
    }

    @Test
    fun aStartThatIsRefusedWhileRecordingEndsTheRecording() {
        service.onStartCommand(start, 0, 1)
        awaitTracking(true)
        awaitListeners(1)
        shadowOf(service).setThrowInStartForeground(SecurityException("revoked"))

        service.onStartCommand(start, 0, 2)

        assertTrue(stopsItself(withinMillis = 3_000))
        awaitListeners(0)
        assertTrue("the tracking notification is gone", shadowOf(service).isForegroundStopped)
        assertEquals(TrackingFailure.PermissionRevoked, host.trackingState.failure.value)
        service.onDestroy()
    }

    @Test
    fun startingWhileAFailedRecordingFinishesTracksAgain() {
        host.mayFinish = CompletableDeferred()
        service.onStartCommand(start, 0, 1)
        awaitListeners(1)
        failTheNextSave()
        awaitTracking(false)

        service.onStartCommand(start, 0, 2)

        awaitTracking(true)
        host.mayFinish.complete(Unit)
        assertFalse(stopsItself(withinMillis = 300))
        service.onDestroy()
    }

    @Test
    fun aRecordingThatFailsLaterOnSaysSoWithANotification() {
        service.onStartCommand(start, 0, 1)
        awaitListeners(1)

        failTheNextSave()

        awaitTitles("Tracking has stopped")
        assertTrue(stopsItself(withinMillis = 10_000))
        assertEquals(host.getString(R.string.home_failure_location_unavailable), shadowOf(problemNotification()).contentText)
        assertEquals("com.bagelorb.dudepark.app.MainActivity", problemNotification().tapped().component?.className)
        service.onDestroy()
    }

    @Test
    fun aResumedRecordingThatFailsLaterOnSaysSoToo() {
        host.trackingSwitch.isOn = true
        service.onStartCommand(null, 0, 1)
        awaitListeners(1)

        failTheNextSave()

        awaitTitles("Tracking has stopped")
        service.onDestroy()
    }

    // Stopping the service would also keep Android from resuming the recording after the restart.
    @Test
    fun aRecordingThatFailsJustBeforeTheAppRestartsNeitherNotifiesNorEndsTheService() {
        host.restart = CompletableDeferred()
        service.onStartCommand(start, 0, 1)
        awaitListeners(1)

        failTheNextSave()

        assertFalse(stopsItself(withinMillis = 300))
        assertEquals(listOf(TRACKING), shownTitles())
        host.restart.complete(Unit) // it didn't come
        awaitTitles("Tracking has stopped")
        assertTrue(stopsItself(withinMillis = 10_000))
        service.onDestroy()
    }

    @Test
    fun stopWhileAFailureWaitsForARestartKeepsItQuiet() {
        host.restart = CompletableDeferred()
        service.onStartCommand(start, 0, 1)
        awaitListeners(1)
        failTheNextSave()
        assertFalse(stopsItself(withinMillis = 300))

        service.onStartCommand(stop, 0, 2)
        host.restart.complete(Unit)

        assertTrue(stopsItself(withinMillis = 10_000))
        assertEquals(emptyList<String>(), shownTitles())
        service.onDestroy()
    }

    @Test
    fun aRecordingResumedAfterARestartTakesTheOldNotificationAway() {
        service.onStartCommand(start, 0, 1)
        awaitListeners(1)
        host.phone.locationEnabled = false
        awaitTitles(TRACKING, BLIND)
        host.phone.locationEnabled = true // the process ends now, so nothing takes the notification away
        val fresh = Robolectric.buildService(TrackingService::class.java).create().get()

        host.trackingSwitch.isOn = true
        fresh.onStartCommand(null, 0, 1)

        assertFalse(BLIND in shownTitles())
        fresh.onDestroy()
        service.onDestroy()
    }

    @Test
    fun aRecordingThatTheUserStoppedDoesNotNotify() {
        service.onStartCommand(start, 0, 1)
        awaitListeners(1)
        holdUpTheNextSave()
        service.onStartCommand(stop, 0, 2)

        host.maySave.completeExceptionally(IllegalStateException("disk full"))

        assertTrue(stopsItself(withinMillis = 10_000))
        assertEquals(emptyList<String>(), shownTitles())
        service.onDestroy()
    }

    @Test
    fun locationSwitchedOffWhileTrackingSaysSoUntilItIsOnAgain() {
        service.onStartCommand(start, 0, 1)
        awaitListeners(1)
        host.phone.locationEnabled = false

        awaitTitles(TRACKING, BLIND)
        assertEquals(host.getString(R.string.home_problem_location_off), shadowOf(problemNotification()).contentText)
        assertEquals("not that of a parking or of tracking", R.drawable.ic_location_off, problemNotification().smallIcon.resId)
        assertEquals(Settings.ACTION_LOCATION_SOURCE_SETTINGS, problemNotification().tapped().action)

        host.phone.locationEnabled = true
        awaitTitles(TRACKING)
        service.onDestroy()
    }

    @Test
    fun withoutBackgroundAccessATapOpensTheSettingsOfTheApp() {
        host.trackingSwitch.isOn = true
        service.onStartCommand(null, 0, 1)
        awaitListeners(1)
        host.trackingState.setBlindness(Blindness.NoBackgroundAccess)

        awaitTitles(TRACKING, BLIND)
        val opened = problemNotification().tapped()
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, opened.action)
        assertEquals("package:${host.packageName}", opened.dataString)
        service.onDestroy()
    }

    @Test
    fun withoutLocsForAnotherReasonATapOpensTheTrackingScreen() {
        service.onStartCommand(start, 0, 1)
        awaitListeners(1)
        host.trackingState.setBlindness(Blindness.NoLocs)

        awaitTitles(TRACKING, BLIND)
        val opened = problemNotification().tapped()
        assertEquals("com.bagelorb.dudepark.app.MainActivity", opened.component?.className)
        assertTrue(asksForTracking(opened))
        val ongoing = shadowOf(notifications).allNotifications.single { shadowOf(it).contentTitle == TRACKING }
        assertFalse("the other one still opens the app where it was", asksForTracking(ongoing.tapped()))
        service.onDestroy()
    }

    @Test
    fun losingReceptionMakesNoSoundButARecordingThatNeverGotALocDoes() {
        service.onStartCommand(start, 0, 1)
        awaitListeners(1)
        host.trackingState.setBlindness(Blindness.NoLocs)
        awaitTitles(TRACKING, BLIND)
        assertFalse(problemNotification().isSilent())

        runBlocking { host.source.emitLoc(aLoc()) }
        awaitTitles(TRACKING)
        host.trackingState.setBlindness(Blindness.NoLocs)
        awaitTitles(TRACKING, BLIND)
        assertTrue(problemNotification().isSilent())

        host.trackingState.setBlindness(Blindness.LocationOff)
        awaitProblemText(R.string.home_problem_location_off)
        assertFalse(problemNotification().isSilent())
        service.onDestroy()
    }

    @Test
    fun aBlindRecordingThatThenFailsGivesOneNotification() {
        service.onStartCommand(start, 0, 1)
        awaitListeners(1)
        host.phone.locationEnabled = false
        awaitTitles(TRACKING, BLIND)

        failTheNextSave()

        assertTrue(stopsItself(withinMillis = 10_000))
        assertEquals(1, shownTitles().count { it != TRACKING })
        assertEquals("Tracking has stopped", shadowOf(problemNotification()).contentTitle)
        service.onDestroy()
    }

    @Test
    fun stopTakesTheNotificationOfABlindRecordingAwayAtOnce() {
        service.onStartCommand(start, 0, 1)
        awaitListeners(1)
        host.phone.locationEnabled = false
        awaitTitles(TRACKING, BLIND)
        host.mayFinish = CompletableDeferred()

        service.onStartCommand(stop, 0, 2)

        assertFalse(BLIND in shownTitles())
        host.mayFinish.complete(Unit)
        assertTrue(stopsItself(withinMillis = 10_000))
        assertFalse(BLIND in shownTitles())
        service.onDestroy()
    }

    @Test
    fun theAppStopsTheServiceByAskingItSoThatItCanFinish() {
        ServiceTrackingController(host).stop()

        val asked = shadowOf(host).nextStartedService
        assertEquals(stop.action, asked?.action)
        assertEquals(stop.component, asked?.component)
    }

    @Test
    fun startTurnsTheSwitchOnAndOnlyStopTurnsItOff() {
        service.onStartCommand(start, 0, 1)
        awaitListeners(1)
        assertTrue(storedSwitch())

        failTheNextSave()
        assertTrue(stopsItself(withinMillis = 10_000))
        service.onDestroy()
        assertTrue("after a failure", storedSwitch())

        Robolectric.buildService(TrackingService::class.java).create().get().onStartCommand(stop, 0, 1)
        assertFalse(storedSwitch())
    }

    @Test
    fun aRefusedStartLeavesTheSwitchOn() {
        shadowOf(service).setThrowInStartForeground(SecurityException("revoked"))

        service.onStartCommand(start, 0, 1)

        assertTrue(storedSwitch())
    }

    @Test
    fun afterARestartItTracksAgainWithoutANotificationAboutAProblem() {
        host.trackingSwitch.isOn = true

        assertEquals(Service.START_STICKY, service.onStartCommand(resumed(), 0, 1))

        awaitTracking(true)
        assertEquals(listOf(TRACKING), shownTitles())
        service.onDestroy()
    }

    @Test
    fun whatTheUserStoppedStaysOffIfAndroidRecreatesTheService() {
        assertEquals(Service.START_NOT_STICKY, service.onStartCommand(null, 0, 1))

        assertFalse(storedSwitch())
        assertFalse(host.trackingState.isTracking.value)
        assertEquals(emptyList<String>(), shownTitles())
    }

    @Test
    fun aResumeWhileTrackingChangesNothing() {
        host.trackingSwitch.isOn = true
        service.onStartCommand(null, 0, 1) // Android recreated it
        awaitListeners(1)

        service.onStartCommand(resumed(), 0, 2)
        service.onStartCommand(resumed(), 0, 3)

        assertEquals(1, host.source.activeLocCollectors)
        assertTrue(host.trackingState.isTracking.value)
        assertEquals(listOf(TRACKING), shownTitles())
        service.onDestroy()
    }

    // The user started tracking before the broadcast came, and left the app: Android then checks a second entry of the foreground again.
    @Test
    fun aResumeThatIsRefusedWhileTrackingLeavesTheRecordingAlone() {
        service.onStartCommand(start, 0, 1)
        awaitTracking(true)
        awaitListeners(1)
        shadowOf(service).setThrowInStartForeground(SecurityException("not from the background"))

        assertEquals(Service.START_STICKY, service.onStartCommand(resumed(), 0, 2))

        assertTrue(host.trackingState.isTracking.value)
        assertEquals(1, host.source.activeLocCollectors)
        assertEquals(listOf(TRACKING), shownTitles())
        service.onDestroy()
    }

    @Test
    fun aResumeThatArrivesAfterStopDoesNotTrack() {
        service.onStartCommand(start, 0, 1)
        val resume = resumed()
        service.onStartCommand(stop, 0, 2)

        assertEquals(Service.START_NOT_STICKY, service.onStartCommand(resume, 0, 3))

        assertTrue(stopsItself(withinMillis = 10_000))
        assertFalse(host.trackingState.isTracking.value)
        assertEquals(emptyList<String>(), shownTitles())
        service.onDestroy()
    }

    @Test
    fun tappingTheNotificationOfARefusedResumeStartsTracking() {
        host.trackingSwitch.isOn = true
        shadowOf(service).setThrowInStartForeground(SecurityException("not from the background"))
        service.onStartCommand(resumed(), 0, 1)
        assertEquals(TrackingFailure.NotResumed, host.trackingState.failure.value)
        assertEquals(host.getString(R.string.tracking_not_resumed_tap), shadowOf(problemNotification()).contentText)
        assertTrue(shadowOf(problemNotification().contentIntent).isForegroundService)
        val tapped = problemNotification().tapped()
        shadowOf(service).setThrowInStartForeground(null)

        service.onStartCommand(tapped, 0, 2)

        awaitTracking(true)
        assertEquals(listOf(TRACKING), shownTitles())
        service.onDestroy()
    }

    // Android 7 has no foreground start by a tap, and needs none.
    @Test
    fun onAndroid7ThatTapStartsTheServiceInTheOrdinaryWay() = onSdk(24) {
        TrackingNotifications(host).showNotResumed(TrackingService.tappedIntent(host))

        assertTrue(shadowOf(problemNotification().contentIntent).isService)
    }

    @Test
    fun whenThatTapIsRefusedTooTheNextOneOpensTheApp() {
        shadowOf(service).setThrowInStartForeground(SecurityException("not from the background"))
        host.trackingSwitch.isOn = true
        service.onStartCommand(null, 0, 1)

        service.onStartCommand(problemNotification().tapped(), 0, 2)

        assertEquals("com.bagelorb.dudepark.app.MainActivity", problemNotification().tapped().component?.className)
        assertEquals(host.getString(R.string.home_failure_not_resumed), shadowOf(problemNotification()).contentText)
    }

    // These versions start the service but give it no locs, and say nothing.
    @Test
    fun onAndroid11To13AResumeAfterARestartNeedsBackgroundLocation() = onSdk(33) {
        appIsVisible(false)
        host.trackingSwitch.isOn = true

        assertEquals(Service.START_NOT_STICKY, service.onStartCommand(resumed(), 0, 1))
        assertEquals(TrackingFailure.NotResumed, host.trackingState.failure.value)
        assertEquals(listOf("Tracking has stopped"), shownTitles())

        shadowOf(host).grantPermissions(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        assertEquals(Service.START_STICKY, service.onStartCommand(resumed(), 0, 2))
        awaitTracking(true)
        service.onDestroy()
    }

    @Test
    fun onAndroid11To13AVisibleAppNeedsNoBackgroundLocationToResume() = onSdk(33) {
        appIsVisible(true)
        host.trackingSwitch.isOn = true

        assertEquals(Service.START_STICKY, service.onStartCommand(resumed(), 0, 1))
        service.onDestroy()
    }

    @Test
    fun theControllerAsksTheServiceToResume() {
        host.trackingSwitch.isOn = true
        ServiceTrackingController(host).resume()

        service.onStartCommand(shadowOf(host).nextStartedService, 0, 1)

        awaitTracking(true)
        service.onDestroy()
    }

    @Test
    fun aResumeThatAndroidDoesNotEvenLetReachTheServiceIsReportedToo() {
        val refusing = object : ContextWrapper(host) {
            override fun startForegroundService(service: Intent): ComponentName = error("not allowed")
        }

        ServiceTrackingController(refusing).resume()

        assertEquals(TrackingFailure.NotResumed, host.trackingState.failure.value)
        assertEquals(listOf("Tracking has stopped"), shownTitles())
    }

    /** What a new process would read. */
    private fun storedSwitch() = TrackingSwitch.of(host).isOn

    private fun appIsVisible(isVisible: Boolean) {
        val process = RunningAppProcessInfo().apply {
            pid = Process.myPid()
            importance = if (isVisible) RunningAppProcessInfo.IMPORTANCE_FOREGROUND else RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE
        }
        shadowOf(host.getSystemService(ActivityManager::class.java)).setProcesses(listOf(process))
    }

    private fun resumed() = TrackingService.resumeIntent(host)

    private fun onSdk(version: Int, test: () -> Unit) {
        val real = Build.VERSION.SDK_INT
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", version)
        try {
            test()
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", real)
        }
    }

    private fun awaitTracking(on: Boolean) = runBlocking { withTimeout(10_000) { host.trackingState.isTracking.first { it == on } } }

    private fun holdUpTheNextSave() {
        host.maySave = CompletableDeferred()
        runBlocking {
            host.source.emitLoc(aLoc())
            withTimeout(10_000) { host.isSaving.await() }
        }
    }

    private fun failTheNextSave() {
        host.maySave = CompletableDeferred<Unit>().apply { completeExceptionally(IllegalStateException("disk full")) }
        runBlocking { host.source.emitLoc(aLoc()) }
    }

    /** Waits until [titles] are those of all notifications, whatever their order. */
    private fun awaitTitles(vararg titles: String) {
        val end = System.nanoTime() + 10_000_000_000
        while (shownTitles().sorted() != titles.sorted() && System.nanoTime() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertEquals(titles.sorted(), shownTitles().sorted())
    }

    private fun problemNotification() = shadowOf(notifications).allNotifications.single { shadowOf(it).contentTitle != TRACKING }

    private fun awaitProblemText(text: Int) {
        val end = System.nanoTime() + 10_000_000_000
        while (shadowOf(problemNotification()).contentText != host.getString(text) && System.nanoTime() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }

    private fun Notification.isSilent() = groupAlertBehavior == Notification.GROUP_ALERT_SUMMARY

    private fun Notification.tapped(): Intent = shadowOf(contentIntent).savedIntent

    /** Waits until [count] recordings listen for locs. */
    private fun awaitListeners(count: Int) = runBlocking {
        withTimeout(10_000) { while (host.source.activeLocCollectors != count) delay(10) }
    }

    /** Runs what the service left for the main thread meanwhile. */
    private fun stopsItself(withinMillis: Long): Boolean {
        val end = System.nanoTime() + withinMillis * 1_000_000
        while (!shadowOf(service).isStoppedBySelf && System.nanoTime() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        return shadowOf(service).isStoppedBySelf
    }

    private fun shownTitles() = shadowOf(notifications).allNotifications.map { shadowOf(it).contentTitle.toString() }

    private companion object {
        const val TRACKING = "Dude Park is tracking your location"
        const val BLIND = "New parkings are not noticed"
    }
}
