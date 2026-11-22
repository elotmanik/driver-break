package com.elotmanik.driverbreak.driver

import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.core.geo.Geo
import com.elotmanik.driverbreak.core.model.Restaurant
import com.elotmanik.driverbreak.driver.bubble.BubbleModel
import com.elotmanik.driverbreak.driver.bubble.BubbleOverlay
import com.elotmanik.driverbreak.driver.bubble.CarMotion
import com.elotmanik.driverbreak.driver.bubble.OfferAnswerListener
import com.elotmanik.driverbreak.driver.bubble.OverlayPermission
import com.elotmanik.driverbreak.driver.home.DriverHomeUiState
import com.elotmanik.driverbreak.driver.home.DriverHomeViewModel
import com.elotmanik.driverbreak.driver.home.SearchPhase
import com.elotmanik.driverbreak.driver.location.ElapsedClock
import com.elotmanik.driverbreak.driver.location.LocationUpdate
import com.elotmanik.driverbreak.driver.location.PositionFreshness
import com.elotmanik.driverbreak.driver.search.PartnerSearchLimits
import com.elotmanik.driverbreak.driver.search.PartnerSearchRepository
import com.elotmanik.driverbreak.driver.voice.VoiceOffer
import com.elotmanik.driverbreak.testing.ExpectedPartner
import com.elotmanik.driverbreak.testing.FakeLocationTracker
import com.elotmanik.driverbreak.testing.FakeVoiceInput
import com.elotmanik.driverbreak.testing.FixturePartnerSearchRepository
import com.elotmanik.driverbreak.testing.FixtureRoute
import com.elotmanik.driverbreak.testing.IdfRouteFixtures
import com.elotmanik.driverbreak.testing.MainDispatcherRule
import com.elotmanik.driverbreak.testing.RoutePoint
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Drives generated over the fictional Île-de-France merchants (#69, #71), replayed
 * into [DriverHomeViewModel] through a fake location tracker.
 *
 * The partner search is the app's own [com.elotmanik.driverbreak.driver.search.PartnerSearch]
 * over the 110 merchants in memory, with no network. Time is the test scheduler's,
 * so the 30 s and 180 s position limits pass without waiting. The routes and the
 * partner expected at each point come from `fixtures/ile-de-france-routes/routes.json`
 * (`node fixtures/generate-routes.mjs`).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class IdfRouteReplayTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val fixtures = loadFixtures
    private val tracker = FakeLocationTracker()
    private val partners = FixturePartnerSearchRepository(fixtures.restaurants)
    private val bubble = RecordingBubbleOverlay()

    /** Virtual time of the test scheduler, which runTest and the view model's delays share. */
    private val clock = ElapsedClock { mainDispatcherRule.dispatcher.scheduler.currentTime }

    /** Lazy: viewModelScope needs the main dispatcher that the rule sets before each test. */
    private val vm by lazy { viewModel(partners) }

    /** Virtual time at which the drive starts. Route times count from here. */
    private var driveStart = 0L

    private fun viewModel(repository: PartnerSearchRepository) = DriverHomeViewModel(
        tracker,
        repository,
        FakeVoiceInput(microphoneGranted = true),
        overlayPermission = OverlayPermission { true },
        bubbleOverlay = bubble,
        clock = clock,
    )

    // ---------- Checks on the routes themselves ----------

    @Test
    fun theRoutesWereBuiltAroundTheAppConstants() {
        assertEquals(PartnerSearchLimits.MIN_SEARCH_RADIUS_METERS, fixtures.appConstants.getValue("minSearchRadiusMeters"), 0.0)
        assertEquals(PartnerSearchLimits.MAX_SEARCH_RADIUS_METERS, fixtures.appConstants.getValue("maxSearchRadiusMeters"), 0.0)
        assertEquals(
            PartnerSearchLimits.SEARCH_REQUERY_MOVEMENT_METERS,
            fixtures.appConstants.getValue("searchRequeryMovementMeters"),
            0.0,
        )
        assertEquals(PositionFreshness.MAX_POSITION_AGE_MILLIS.toDouble(), fixtures.appConstants.getValue("maxPositionAgeMillis"), 0.0)
        assertEquals(
            PositionFreshness.NO_FRESH_POSITION_TIMEOUT_MILLIS.toDouble(),
            fixtures.appConstants.getValue("noFreshPositionTimeoutMillis"),
            0.0,
        )
        assertEquals(
            CarMotion.STOPPED_BELOW_METERS_PER_SECOND.toDouble(),
            fixtures.appConstants.getValue("stoppedBelowMetersPerSecond"),
            0.0,
        )
    }

    @Test
    fun theAppSearchFindsThePartnerTheGeneratorExpectsAtEveryRoutePoint() = runTest {
        assertEquals(110, fixtures.restaurants.size)
        var points = 0
        for (route in fixtures.routes) {
            for (point in route.points) {
                val found = (partners.findNearestPartner(point.latitude, point.longitude) as Outcome.Success).value
                val where = "${route.name}#${point.index} ${point.label.orEmpty()}"
                assertEquals(where, point.expectedPartner?.id, found?.id)
                assertEquals(where, point.expectedPartner?.distanceMeters, found?.distanceMeters)
                points++
            }
        }
        assertTrue("only $points points", points > 100)
    }

    // ---------- 1, 2, 12: a drive across the communes ----------

    @Test
    fun aDriveAcrossTheCommunesShowsTheNearestPartnerInTheBandAtEveryPoint() = runTest {
        val route = fixtures.route("south-to-north")
        startSearch()

        drive(route.points) { point ->
            assertShows(point.expectedPartner, route, point)
            val found = phase() as? SearchPhase.PartnerFound
            if (found != null) {
                val restaurant = fixtures.restaurant(found.partner.id)
                assertEquals(restaurant.name, found.partner.name)
                assertEquals(restaurant.offerText, found.partner.offerText)
                assertEquals(restaurant.parkingInfo, found.partner.parkingInfo)
            }
        }

        // 100 m between fixes, more than the 50 m that starts another query: one query per fix.
        assertEquals(route.points.size, partners.requests.size)
        assertEquals(1, tracker.activeCount)
    }

    @Test
    fun aCommuneBorderDoesNotFilterThePartnerTheNearestInTheBandWins() = runTest {
        val route = fixtures.route("south-to-north")
        startSearch()
        val shownCities = mutableSetOf<String>()
        var pointsWithTwoCitiesInTheBand = 0

        drive(route.points) { point ->
            val partner = (phase() as? SearchPhase.PartnerFound)?.partner ?: return@drive
            shownCities += fixtures.cityOf.getValue(partner.id)
            val inBand = eligibleInBand(point)
            val cities = inBand.map { fixtures.cityOf.getValue(it.first.id) }.toSet()
            if (cities.size < 2) return@drive
            pointsWithTwoCitiesInTheBand++
            // Merchants of two communes are 200 to 500 m away: the nearest wins, whatever its commune.
            assertEquals("${route.name}#${point.index}", inBand.minBy { it.second }.first.id, partner.id)
        }

        assertTrue("no point had merchants of two communes in the band", pointsWithTwoCitiesInTheBand > 0)
        assertEquals(setOf("Cachan", "Arcueil", "Gentilly", "Paris"), shownCities)
    }

    // ---------- 3: entering and leaving the band ----------

    @Test
    fun enteringTheBandAnnouncesThePartnerOnceAndLeavingItShowsNoPartner() = runTest {
        val route = fixtures.route("band-in-out")
        val isolated = fixtures.facts.getValue("isolatedMerchant")
        startSearch()
        val announcements = Announcements()

        drive(route.until("outside-start")) { announcements.sample(vm.uiState.value) }
        assertEquals(SearchPhase.NoPartnerInRange, phase())

        drive(route.after("outside-start", last = "enter")) { announcements.sample(vm.uiState.value) }
        val entered = requireNotNull(foundOffer())
        assertEquals(isolated, entered.restaurantId)

        // Closer, then farther, still in the band: the same offer, not announced again.
        drive(route.after("enter", last = "closest")) { announcements.sample(vm.uiState.value) }
        assertSame(entered, foundOffer())
        assertEquals(350, (phase() as SearchPhase.PartnerFound).partner.distanceMeters)

        drive(route.after("closest", last = "leave")) { announcements.sample(vm.uiState.value) }
        assertEquals(SearchPhase.NoPartnerInRange, phase())

        drive(route.after("leave")) { announcements.sample(vm.uiState.value) }
        assertEquals(isolated, foundOffer()?.restaurantId)

        // Once on entry, and once more on coming back after leaving the band, unanswered.
        assertEquals(listOf(isolated, isolated), announcements.ids)
        assertEquals(route.points.size, partners.requests.size)
    }

    @Test
    fun aDeclinedPartnerIsNotAnnouncedAgainWhenTheDriveComesBackDuringTheSameSearch() = runTest {
        val route = fixtures.route("band-in-out")
        val isolated = fixtures.facts.getValue("isolatedMerchant")
        startSearch()
        val announcements = Announcements()

        drive(route.until("enter")) { announcements.sample(vm.uiState.value) }
        vm.onOfferDeclined(requireNotNull(foundOffer()))
        drive(route.after("enter")) { announcements.sample(vm.uiState.value) }

        assertEquals(isolated, (phase() as SearchPhase.PartnerFound).partner.id)
        assertNull(foundOffer())
        assertEquals(listOf(isolated), announcements.ids)

        // A new search may offer it again.
        vm.onStopSearch()
        vm.onLookingForFood()
        drive(listOf(route.point("closest-again")))
        assertEquals(isolated, foundOffer()?.restaurantId)
    }

    @Test
    fun anExpiredOfferIsNotAnnouncedAgainWhenTheDriveComesBackDuringTheSameSearch() = runTest {
        val route = fixtures.route("band-in-out")
        val isolated = fixtures.facts.getValue("isolatedMerchant")
        startSearch()
        val announcements = Announcements()

        drive(route.until("enter")) { announcements.sample(vm.uiState.value) }
        vm.onOfferDismissed(requireNotNull(foundOffer()))
        drive(route.after("enter")) { announcements.sample(vm.uiState.value) }

        assertEquals(isolated, (phase() as SearchPhase.PartnerFound).partner.id)
        assertNull(foundOffer())
        assertEquals(listOf(isolated), announcements.ids)

        // A new search may offer it again.
        vm.onStopSearch()
        vm.onLookingForFood()
        drive(listOf(route.point("closest-again")))
        assertEquals(isolated, foundOffer()?.restaurantId)
    }

    // ---------- 4: a dense Paris cluster ----------

    @Test
    fun aDenseClusterProposesOnlyTheNearestPartnerInTheBandAndIgnoresCloserOnes() = runTest {
        val route = fixtures.route("alesia-stop-and-jitter")
        val center = route.point("center")
        startSearch()

        drive(route.until("center"))

        val partner = (phase() as SearchPhase.PartnerFound).partner
        assertEquals("fixture-idf-paris-05", partner.id)
        assertEquals(247, partner.distanceMeters)
        val around = fixtures.restaurants.map { it to distance(center, it) }
        val closerEligible = around.filter { (r, d) -> r.validated && r.offerActive && d < PartnerSearchLimits.MIN_SEARCH_RADIUS_METERS }
        // Three eligible merchants are closer, under 200 m, and are not proposed.
        assertEquals(listOf("fixture-idf-paris-01", "fixture-idf-paris-02", "fixture-idf-paris-03"), closerEligible.map { it.first.id }.sorted())
        // Several are in the band; one partner is shown, the nearest.
        val inBand = eligibleInBand(center)
        assertTrue(inBand.size > 1)
        assertEquals(partner.id, inBand.minBy { it.second }.first.id)
    }

    @Test
    fun atAStrictlyEqualDistanceTheSmallerIdWins() = runTest {
        val center = fixtures.route("alesia-stop-and-jitter").point("center")
        val nearest = fixtures.restaurant("fixture-idf-paris-05")

        // Same position as paris-05, so the distance is exactly the same.
        for ((twinId, winner) in listOf("fixture-idf-paris-00-twin" to "fixture-idf-paris-00-twin", "fixture-idf-paris-99-twin" to nearest.id)) {
            val repository = FixturePartnerSearchRepository(fixtures.restaurants + nearest.copy(id = twinId))
            val found = (repository.findNearestPartner(center.latitude, center.longitude) as Outcome.Success).value
            assertEquals(winner, found?.id)
        }
        val twinVm = viewModel(FixturePartnerSearchRepository(fixtures.restaurants + nearest.copy(id = "fixture-idf-paris-00-twin")))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { twinVm.uiState.collect {} }
        twinVm.onLookingForFood()
        tracker.send(LocationUpdate.Position(center.latitude, center.longitude, center.speedMetersPerSecond))
        val shown = ((twinVm.uiState.value as DriverHomeUiState.Searching).phase as SearchPhase.PartnerFound).partner
        assertEquals("fixture-idf-paris-00-twin", shown.id)
    }

    // ---------- 5: exactly on the bounds ----------

    @Test
    fun theBandIncludes200And500MetersExactlyAndExcludes199Point9And500Point1() = runTest {
        val route = fixtures.route("bounds")
        val isolated = fixtures.restaurant(fixtures.facts.getValue("isolatedMerchant"))
        startSearch()

        for ((label, nominal) in listOf("bound-500.1" to 500.1, "bound-200.0" to 200.0, "bound-199.9" to 199.9, "bound-500.0" to 500.0)) {
            val point = route.point(label)
            val d = distance(point, isolated)
            // The generator puts the point on the bound to a tenth of a micrometer, on the side named.
            assertEquals(label, nominal, d, 1e-6)
            drive(listOf(point))
            val shown = (phase() as? SearchPhase.PartnerFound)?.partner
            when (label) {
                "bound-200.0" -> {
                    assertTrue(d >= PartnerSearchLimits.MIN_SEARCH_RADIUS_METERS)
                    assertEquals(isolated.id, shown?.id)
                    assertEquals(200, shown?.distanceMeters)
                }
                "bound-500.0" -> {
                    assertTrue(d <= PartnerSearchLimits.MAX_SEARCH_RADIUS_METERS)
                    assertEquals(isolated.id, shown?.id)
                    assertEquals(500, shown?.distanceMeters)
                }
                "bound-199.9" -> assertNotEquals(isolated.id, shown?.id)
                "bound-500.1" -> assertEquals(SearchPhase.NoPartnerInRange, phase())
            }
            assertShows(point.expectedPartner, route, point)
        }
        assertEquals(4, partners.requests.size)
    }

    // ---------- 6: fast drive ----------

    @Test
    fun aFastDriveKeepsSearchingQueriesOnlyEvery50MetersAndDoesNotRepeatAnOffer() = runTest {
        val route = fixtures.route("fast-italie-to-mouffetard")
        startSearch()
        val announcements = Announcements()

        // Delivered 30 s after it was fixed: too old to search from.
        drive(route.until("stale-first-fix"))
        assertEquals(SearchPhase.FindingPosition, phase())
        assertEquals(0, partners.requests.size)

        val queried = mutableListOf<RoutePoint>()
        drive(route.after("stale-first-fix")) { point ->
            if (partners.requests.lastOrNull() == point.latitude to point.longitude && queried.lastOrNull() != point) {
                queried += point
            }
            // The result on screen is the one of the last position queried.
            assertShows(queried.last().expectedPartner, route, point)
            announcements.sample(vm.uiState.value)
        }

        // 37.5 m between fixes at 25 m/s: every other fix has moved 50 m or more.
        val moving = route.after("stale-first-fix")
        assertEquals(moving.filterIndexed { i, _ -> i % 2 == 0 }.map { it.index }, queried.map { it.index })
        assertEquals(queried.size, partners.requests.size)
        // Speed suppresses nothing: offers are announced, each once while it stays the result.
        val expectedAnnouncements = mutableListOf<String>()
        var previous: String? = null
        for (point in queried) {
            val id = point.expectedPartner?.id
            if (id != null && id != previous) expectedAnnouncements += id
            previous = id
        }
        assertTrue(expectedAnnouncements.size > 3)
        assertEquals(expectedAnnouncements, announcements.ids)
        assertEquals(route.point("mouffetard").expectedPartner?.id, (phase() as SearchPhase.PartnerFound).partner.id)
    }

    // ---------- 7, 8: stop, jitter, late fix, jumps ----------

    @Test
    fun stoppingOnTheSpotNeitherQueriesAgainNorReplaysTheOfferAndTheSearchGoesOn() = runTest {
        val route = fixtures.route("alesia-stop-and-jitter")
        startSearch()
        drive(route.until("center"))
        val offer = requireNotNull(foundOffer())
        val requests = partners.requests.size
        assertFalse(bubble.models.last().carStopped)

        drive(route.after("center", last = "stopped"))
        assertTrue("0 m/s is stopped", bubble.models.last().carStopped)
        drive(route.after("stopped", last = "just-under-1-mps"))
        assertTrue("0.99 m/s is stopped", bubble.models.last().carStopped)
        drive(route.after("just-under-1-mps", last = "moving-at-1-mps"))
        assertFalse("1 m/s is not stopped", bubble.models.last().carStopped)

        // The same place, then GPS jitter of up to 45 m: no query, and the same offer.
        assertEquals(requests, partners.requests.size)
        assertSame(offer, foundOffer())
        assertEquals(1, tracker.activeCount)
    }

    @Test
    fun jitterUnder50MetersDoesNotQueryALateFixIsIgnoredAndAJumpQueriesAgain() = runTest {
        val route = fixtures.route("alesia-stop-and-jitter")
        startSearch()
        drive(route.until("center"))
        val atCenter = (phase() as SearchPhase.PartnerFound).partner
        val requests = partners.requests.size

        drive(route.after("center", last = "moving-at-1-mps")) { point ->
            // The jitter points would find other partners on their own: the search stays on the center result.
            assertEquals("#${point.index}", atCenter, (phase() as SearchPhase.PartnerFound).partner)
        }
        assertEquals(requests, partners.requests.size)

        // Fixed before the position in use and 400 m away: delivered out of order, ignored.
        val late = route.point("out-of-order")
        assertTrue(late.fixedAtMillis < route.point("moving-at-1-mps").fixedAtMillis)
        drive(listOf(late))
        assertEquals(requests, partners.requests.size)
        assertEquals(atCenter, (phase() as SearchPhase.PartnerFound).partner)

        // 60 m from the center: queries again, and the result follows the new position.
        drive(listOf(route.point("jump-60m")))
        assertEquals(requests + 1, partners.requests.size)
        assertShows(route.point("jump-60m").expectedPartner, route, route.point("jump-60m"))
        assertNotEquals(atCenter.id, (phase() as SearchPhase.PartnerFound).partner.id)

        drive(listOf(route.point("jump-400m")))
        assertEquals(requests + 2, partners.requests.size)
        assertShows(route.point("jump-400m").expectedPartner, route, route.point("jump-400m"))
    }

    // ---------- 9: GPS lost, then back ----------

    @Test
    fun aTunnelGoesBackToFindingThePositionAndTheSearchResumesWhenTheSignalReturns() = runTest {
        val route = fixtures.route("tunnel-maison-blanche")
        startSearch()
        drive(route.until("tunnel-entry"))
        val entry = route.point("tunnel-entry")
        assertShows(entry.expectedPartner, route, entry)
        val requests = partners.requests.size

        advanceTo(entry.fixedAtMillis + PositionFreshness.MAX_POSITION_AGE_MILLIS - 1)
        assertShows(entry.expectedPartner, route, entry)
        advanceTo(entry.fixedAtMillis + PositionFreshness.MAX_POSITION_AGE_MILLIS)
        assertEquals(SearchPhase.FindingPosition, phase())

        // Out of the tunnel 60 s later, at the same place: it queries again.
        val exit = route.point("tunnel-exit")
        assertEquals(entry.latitude to entry.longitude, exit.latitude to exit.longitude)
        drive(listOf(exit))
        assertEquals(requests + 1, partners.requests.size)
        assertShows(exit.expectedPartner, route, exit)

        val last = route.point("signal-lost-after")
        drive(listOf(last))
        assertShows(last.expectedPartner, route, last)

        // Then no position at all: still searching just before 180 s, ended with a message at 180 s.
        advanceTo(last.fixedAtMillis + PositionFreshness.NO_FRESH_POSITION_TIMEOUT_MILLIS - 1)
        assertEquals(SearchPhase.FindingPosition, phase())
        advanceTo(last.fixedAtMillis + PositionFreshness.NO_FRESH_POSITION_TIMEOUT_MILLIS)
        assertEquals(DriverHomeUiState.Idle(errorRes = R.string.error_position_timeout), vm.uiState.value)
        assertEquals(0, tracker.activeCount)
    }

    // ---------- 10: location permission ----------

    @Test
    fun withoutThePreciseLocationPermissionTheSearchDoesNotStartAndSaysWhy() = runTest {
        tracker.permissionGranted = false
        observe()

        vm.onLookingForFood()
        vm.onPermissionRequestShown()
        vm.onPermissionResult(granted = false)
        drive(fixtures.route("south-to-north").points.take(3))

        assertEquals(
            DriverHomeUiState.Idle(errorRes = R.string.error_location_permission, canOpenSettings = true),
            vm.uiState.value,
        )
        assertEquals(0, tracker.startCount)
        assertEquals(0, partners.requests.size)
    }

    @Test
    fun losingThePermissionDuringTheDriveEndsTheSearchWithAMessage() = runTest {
        val route = fixtures.route("south-to-north")
        startSearch()
        drive(route.points.take(5))
        assertEquals(5, partners.requests.size)

        tracker.send(LocationUpdate.PermissionMissing)
        drive(route.points.subList(5, 8))

        assertEquals(
            DriverHomeUiState.Idle(errorRes = R.string.error_location_permission, canOpenSettings = true),
            vm.uiState.value,
        )
        assertEquals(0, tracker.activeCount)
        assertEquals(5, partners.requests.size)
    }

    // ---------- 2, 11: merchants that are not partners ----------

    @Test
    fun aMerchantWithItsOfferOffOrNotValidatedIsNeverProposed() = runTest {
        val route = fixtures.route("ineligible-merchants")
        startSearch()

        // Place d'Italie: paris-11, offer off, is the nearest in the band. The next one is proposed.
        drive(route.until("offer-off-nearest"))
        assertNearerButNotProposed("fixture-idf-paris-11", route.point("offer-off-nearest"), validated = true, offerActive = false)

        // Alésia: paris-04, not validated, is the nearest in the band.
        drive(route.after("offer-off-nearest", last = "pending-nearest"))
        assertNearerButNotProposed("fixture-idf-paris-04", route.point("pending-nearest"), validated = false, offerActive = true)

        // Alone in the band: nobody is proposed.
        for ((label, fact) in listOf("offer-off-alone" to "offerOffAlone", "pending-alone" to "pendingAlone")) {
            val point = route.point(label)
            drive(listOf(point))
            val merchant = fixtures.restaurant(fixtures.facts.getValue(fact))
            assertFalse(merchant.validated && merchant.offerActive)
            assertTrue(label, distance(point, merchant) in PartnerSearchLimits.MIN_SEARCH_RADIUS_METERS..PartnerSearchLimits.MAX_SEARCH_RADIUS_METERS)
            assertEquals(label, SearchPhase.NoPartnerInRange, phase())
        }

        // An eligible merchant under 200 m, and nobody in the band: no partner.
        val point = route.point("only-too-close")
        drive(listOf(point))
        val tooClose = fixtures.restaurant(fixtures.facts.getValue("tooCloseOnly"))
        assertTrue(tooClose.validated && tooClose.offerActive)
        assertTrue(distance(point, tooClose) < PartnerSearchLimits.MIN_SEARCH_RADIUS_METERS)
        assertEquals(SearchPhase.NoPartnerInRange, phase())
        assertEquals(route.points.size, partners.requests.size)
    }

    // ---------- Helpers ----------

    /** Observes the state as the driver home does. */
    private fun TestScope.observe(): Job =
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }

    private fun TestScope.startSearch() {
        observe()
        vm.onLookingForFood()
        assertEquals(SearchPhase.FindingPosition, phase())
        driveStart = testScheduler.currentTime
    }

    /** Moves virtual time to [routeMillis] after the drive start and runs what is due. */
    private fun TestScope.advanceTo(routeMillis: Long) {
        val delta = driveStart + routeMillis - testScheduler.currentTime
        if (delta > 0) advanceTimeBy(delta)
        runCurrent()
    }

    /** Delivers each fix at its time, stamped with the time it was fixed, then calls [afterEach]. */
    private fun TestScope.drive(points: List<RoutePoint>, afterEach: (RoutePoint) -> Unit = {}) {
        for (point in points) {
            advanceTo(point.atMillis)
            tracker.send(
                LocationUpdate.Position(
                    latitude = point.latitude,
                    longitude = point.longitude,
                    speedMetersPerSecond = point.speedMetersPerSecond,
                    fixedAtElapsedMillis = driveStart + point.fixedAtMillis,
                ),
            )
            afterEach(point)
        }
    }

    private fun phase(): SearchPhase? = (vm.uiState.value as? DriverHomeUiState.Searching)?.phase

    private fun foundOffer(): VoiceOffer? = (phase() as? SearchPhase.PartnerFound)?.offer

    private fun assertShows(expected: ExpectedPartner?, route: FixtureRoute, point: RoutePoint) {
        val where = "${route.name}#${point.index} ${point.label.orEmpty()}"
        val phase = phase()
        if (expected == null) {
            assertEquals(where, SearchPhase.NoPartnerInRange, phase)
            return
        }
        val found = phase as? SearchPhase.PartnerFound ?: throw AssertionError("$where: expected ${expected.id}, was $phase")
        assertEquals(where, expected.id, found.partner.id)
        assertEquals(where, expected.distanceMeters, found.partner.distanceMeters)
    }

    private fun assertNearerButNotProposed(id: String, point: RoutePoint, validated: Boolean, offerActive: Boolean) {
        val merchant = fixtures.restaurant(id)
        assertEquals(validated, merchant.validated)
        assertEquals(offerActive, merchant.offerActive)
        val shown = (phase() as SearchPhase.PartnerFound).partner
        assertNotEquals(id, shown.id)
        assertEquals(point.expectedPartner?.id, shown.id)
        val merchantDistance = distance(point, merchant)
        assertTrue(merchantDistance >= PartnerSearchLimits.MIN_SEARCH_RADIUS_METERS)
        assertTrue("$id is not nearer than ${shown.id}", merchantDistance < distance(point, fixtures.restaurant(shown.id)))
    }

    /** Eligible merchants 200 to 500 m from [point], with their distance. */
    private fun eligibleInBand(point: RoutePoint): List<Pair<Restaurant, Double>> =
        fixtures.restaurants
            .filter { it.validated && it.offerActive }
            .map { it to distance(point, it) }
            .filter { (_, d) -> d in PartnerSearchLimits.MIN_SEARCH_RADIUS_METERS..PartnerSearchLimits.MAX_SEARCH_RADIUS_METERS }

    private fun distance(point: RoutePoint, restaurant: Restaurant): Double = Geo.distanceMeters(
        point.latitude,
        point.longitude,
        restaurant.location.geopoint.latitude,
        restaurant.location.geopoint.longitude,
    )

    /**
     * The offers the voice prompt would start, sampled after each fix: a new offer
     * instance on screen. The view model keeps the same instance while the same
     * partner stays the result, so the announcement is not restarted.
     */
    private class Announcements {
        val ids = mutableListOf<String>()
        private var last: VoiceOffer? = null

        fun sample(state: DriverHomeUiState) {
            val offer = ((state as? DriverHomeUiState.Searching)?.phase as? SearchPhase.PartnerFound)?.offer
            if (offer != null && offer !== last) ids += offer.restaurantId
            last = offer
        }
    }

    private class RecordingBubbleOverlay : BubbleOverlay {
        val models = mutableListOf<BubbleModel>()

        override val permissionLost: Flow<Unit> = emptyFlow()

        override fun update(model: BubbleModel) {
            models += model
        }

        override fun setAnswerListener(listener: OfferAnswerListener?) = Unit

        override fun release(owner: OfferAnswerListener) = Unit
    }

    private companion object {
        /** Read once: the files do not change during the run. */
        val loadFixtures: IdfRouteFixtures by lazy {
            val loader = requireNotNull(IdfRouteReplayTest::class.java.classLoader)
            fun read(path: String) = requireNotNull(loader.getResource(path)) { "$path is missing: run the tests with Gradle" }.readText()
            IdfRouteFixtures(read(IdfRouteFixtures.MERCHANTS_PATH), read(IdfRouteFixtures.ROUTES_PATH))
        }
    }
}
