package com.example.car_logger

import android.net.testUri
import com.example.car_logger.data.insights.InsightsTimeGranularity
import com.example.car_logger.data.local.PreferencesManager
import com.example.car_logger.data.local.entity.CarEntity
import com.example.car_logger.data.model.Car
import com.example.car_logger.services.OdometerSyncService
import com.example.car_logger.telemetry.TelemetryTestFixtures.FakeCarDao
import com.example.car_logger.telemetry.TelemetryTestFixtures.FakeChargingSessionDao
import com.example.car_logger.telemetry.TelemetryTestFixtures.FakeOdometerLogDao
import com.example.car_logger.telemetry.TelemetryTestFixtures.createJwt
import com.example.car_logger.telemetry.TelemetryTestFixtures.createMockClient
import com.example.car_logger.telemetry.TelemetryTestFixtures.createTestPreferencesManager
import com.example.car_logger.ui.screens.home.HomeTelemetryController
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class HomeTelemetryControllerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var controllerScope: CoroutineScope

    @Before
    fun setUp() {
        controllerScope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        controllerScope.cancel()
    }

    private fun createController(
        prefs: PreferencesManager,
        carDao: FakeCarDao,
        syncService: OdometerSyncService,
        carsFlow: MutableStateFlow<List<Car>> = MutableStateFlow(emptyList()),
        toasts: Channel<String> = Channel(Channel.UNLIMITED)
    ): HomeTelemetryController = HomeTelemetryController(
        scope = controllerScope,
        carDao = carDao,
        preferencesManager = prefs,
        odometerSyncService = syncService,
        cars = carsFlow,
        insightsGranularity = MutableStateFlow(InsightsTimeGranularity.WEEKLY),
        insightsPeriodOffset = MutableStateFlow(0),
        tryEmitToast = { toasts.trySend(it) },
        emitToast = { toasts.send(it) }
    )

    private suspend fun awaitToast(toasts: Channel<String>): String = withTimeout(5_000) { toasts.receive() }

    @Test
    fun `handleOAuthCallback connects Tesla, syncs Tesla vehicle, and notifies Wall Connector and Supercharger sync`() = runBlocking {
        val prefs = createTestPreferencesManager(tempFolder, "oauth_tesla_${System.nanoTime()}")
        prefs.setTeslaCredentials("tesla-cid", "tesla-csec", null)
        val futureExp = Instant.now().epochSecond + 3600L
        val jwt = createJwt(
            scp = listOf("openid", "vehicle_device_data", "energy_device_data", "vehicle_charging_cmds"),
            expEpochSec = futureExp
        )

        val teslaCar = Car(id = "m3", make = "Tesla", model = "Model 3", year = 2024, vin = "5YJ3E1EA1PF000001", isEv = true)
        val smartcarCar = Car(id = "gm", make = "Chevrolet", model = "Blazer EV", year = 2025, isEv = true)
        val carDao = FakeCarDao().apply {
            insertCar(CarEntity.fromModel(teslaCar))
            insertCar(CarEntity.fromModel(smartcarCar))
        }
        val chargingDao = FakeChargingSessionDao()

        val requestedUrls = mutableListOf<String>()
        val client = createMockClient { url, _ ->
            requestedUrls.add(url)
            when {
                url.contains("/oauth2/v3/token") -> {
                    200 to """{"access_token":"$jwt","refresh_token":"ref_tok","expires_in":28800}"""
                }
                url.endsWith("/api/1/vehicles") -> {
                    200 to """{"response":[{"id":1,"vin":"5YJ3E1EA1PF000001","state":"online"}]}"""
                }
                url.contains("/vehicle_data?") -> {
                    200 to """{"response":{"vehicle_state":{"odometer":15234.6}}}"""
                }
                url.endsWith("/api/1/products") -> {
                    200 to """
                        {
                          "response": [
                            {
                              "energy_site_id": "9988",
                              "resource_type": "wall_connector",
                              "components": { "wall_connectors": [{ "din": "1457768-02-G--GEN3" }] }
                            }
                          ]
                        }
                    """.trimIndent()
                }
                url.contains("/telemetry_history") -> {
                    200 to """
                        {
                          "response": {
                            "time_series": [
                              {
                                "charge_start_time": "2026-11-15T20:00:00-08:00",
                                "charge_stop_time": "2026-11-15T22:00:00-08:00",
                                "charge_energy_imported": 12000,
                                "din": "1457768-02-G--GEN3",
                                "vin": "5YJ3E1EA1PF000001"
                              }
                            ]
                          }
                        }
                    """.trimIndent()
                }
                url.contains("/api/1/dx/charging/history") -> {
                    200 to """
                        {
                          "response": {
                            "data": [
                              {
                                "sessionId": "sc_1",
                                "vin": "5YJ3E1EA1PF000001",
                                "siteLocationName": "Test SC",
                                "chargeStartDateTime": "2026-11-14T10:00:00Z",
                                "chargeStopDateTime": "2026-11-14T10:20:00Z",
                                "fees": [{ "feeType": "CHARGING", "uom": "kwh", "usageBase": 20.0, "netDue": 8.0 }]
                              }
                            ],
                            "hasMore": false
                          }
                        }
                    """.trimIndent()
                }
                else -> error("Unexpected URL: $url")
            }
        }

        val syncService = OdometerSyncService(prefs, carDao, FakeOdometerLogDao(), chargingDao, client).apply {
            wakePollDelayMs = 0L
        }
        val toasts = Channel<String>(Channel.UNLIMITED)
        val controller = createController(prefs, carDao, syncService, toasts = toasts)

        controller.handleOAuthCallback(testUri("carlogger://oauth/tesla?code=auth_code_123"))

        assertEquals("Tesla connected. Syncing odometer...", awaitToast(toasts))
        assertTrue(awaitToast(toasts).contains("15,235 mi"))
        assertTrue(awaitToast(toasts).contains("Wall Connector"))
        assertTrue(awaitToast(toasts).contains("Supercharger"))
        assertEquals(2, chargingDao.sessions.size)
        assertFalse(requestedUrls.any { it.contains("smartcar") })
    }

    @Test
    fun `handleOAuthCallback connects Smartcar v3 without calling Tesla endpoints`() = runBlocking {
        val prefs = createTestPreferencesManager(tempFolder, "oauth_smartcar_${System.nanoTime()}")
        prefs.setSmartcarCredentials("client_test_v3", "secret_v3", null)

        val gmCar = Car(id = "gm", make = "Chevrolet", model = "Blazer EV", year = 2025, isEv = true)
        val carDao = FakeCarDao().apply { insertCar(CarEntity.fromModel(gmCar)) }
        val requestedUrls = mutableListOf<String>()

        val client = createMockClient { url, _ ->
            requestedUrls.add(url)
            when {
                url.contains("iam.smartcar.com/oauth2/token") -> {
                    200 to """{"access_token":"sc_v3_tok","expires_in":3600}"""
                }
                url.endsWith("/v3/connections") -> {
                    200 to """{"data":[{"id":"conn_1","attributes":{"vehicleId":"veh_1","userId":"usr_1"}}]}"""
                }
                url.contains("/v3/vehicles/veh_1/signals/odometer-traveleddistance") -> {
                    200 to """{"data":{"attributes":{"body":{"value":8420.2,"unit":"miles"}}}}"""
                }
                else -> error("Unexpected URL: $url")
            }
        }

        val syncService = OdometerSyncService(prefs, carDao, FakeOdometerLogDao(), FakeChargingSessionDao(), client)
        val toasts = Channel<String>(Channel.UNLIMITED)
        val controller = createController(prefs, carDao, syncService, toasts = toasts)

        controller.handleOAuthCallback(testUri("carlogger://oauth/smartcar?user_id=usr_1&vehicle_id=veh_1"))

        assertEquals("Smartcar connected. Syncing odometer...", awaitToast(toasts))
        assertTrue(awaitToast(toasts).contains("8,420 mi"))
        assertEquals(8420, carDao.getCarById("gm")?.odometer)
        assertFalse(requestedUrls.any { it.contains("tesla") })
    }

    @Test
    fun `handleOAuthCallback failure emits error toast without syncing vehicles`() = runBlocking {
        val prefs = createTestPreferencesManager(tempFolder, "oauth_err_${System.nanoTime()}")
        val carDao = FakeCarDao()
        var httpCalls = 0
        val client = createMockClient { url, _ ->
            httpCalls++
            error("Unexpected call: $url")
        }
        val syncService = OdometerSyncService(prefs, carDao, FakeOdometerLogDao(), FakeChargingSessionDao(), client)
        val toasts = Channel<String>(Channel.UNLIMITED)
        val controller = createController(prefs, carDao, syncService, toasts = toasts)

        controller.handleOAuthCallback(
            testUri("carlogger://oauth/tesla?error=access_denied&error_description=User+denied+access")
        )

        assertTrue(awaitToast(toasts).contains("User denied access"))
        assertEquals(0, httpCalls)
    }

    @Test
    fun `manual sync triggers delegate active Tesla and Smartcar venue flows and unconfigured fallbacks`() = runBlocking {
        val unconfiguredPrefs = createTestPreferencesManager(tempFolder, "manual_unconf_${System.nanoTime()}")
        val emptyDao = FakeCarDao()
        val unconfiguredClient = createMockClient { url, _ ->
            when {
                url.contains("iam.smartcar.com/oauth2/token") -> 200 to """{"access_token":"sc_v3_tok","expires_in":3600}"""
                url.endsWith("/v3/connections") -> 200 to """{"data":[]}"""
                else -> 404 to """{"error":"not_found"}"""
            }
        }
        val unconfiguredSync = OdometerSyncService(
            unconfiguredPrefs,
            emptyDao,
            FakeOdometerLogDao(),
            FakeChargingSessionDao(),
            unconfiguredClient
        )
        val unconfiguredToasts = Channel<String>(Channel.UNLIMITED)
        val unconfiguredCtrl = createController(unconfiguredPrefs, emptyDao, unconfiguredSync, toasts = unconfiguredToasts)

        unconfiguredCtrl.syncWallConnectorCharging()
        assertEquals("Tesla isn't connected — set up in Settings", awaitToast(unconfiguredToasts))
        unconfiguredCtrl.syncWorkCharging()
        assertEquals("Connect Tesla in Settings to capture work charging", awaitToast(unconfiguredToasts))
        unconfiguredCtrl.syncPublicCharging()
        assertEquals("Connect Tesla or Smartcar in Settings to sync public charging", awaitToast(unconfiguredToasts))

        // Active venue delegation with cars loaded from carDao fallback & both Tesla + Smartcar configured
        val prefs = createTestPreferencesManager(tempFolder, "manual_active_${System.nanoTime()}")
        val futureExp = Instant.now().epochSecond + 3600L
        val jwt = createJwt(
            scp = listOf("openid", "vehicle_device_data", "energy_device_data", "vehicle_charging_cmds", "vehicle_location"),
            expEpochSec = futureExp
        )
        prefs.setTeslaCredentials("tesla-cid", "tesla-csec", jwt)
        prefs.setSmartcarCredentials("client_test_v3", "secret_v3", null)
        prefs.setWorkLocation(42.3314, -83.0458, 250)

        val teslaCar = Car(id = "m3", make = "Tesla", model = "Model 3", year = 2024, vin = "5YJ3E1EA1PF000001", isEv = true)
        val gmCar = Car(id = "gm", make = "Chevrolet", model = "Blazer EV", year = 2025, isEv = true)
        val carDao = FakeCarDao().apply {
            insertCar(CarEntity.fromModel(teslaCar))
            insertCar(CarEntity.fromModel(gmCar))
        }
        val chargingDao = FakeChargingSessionDao()
        val client = createMockClient { url, _ ->
            when {
                url.endsWith("/api/1/products") -> 200 to """
                    {"response":[{"energy_site_id":"9988","resource_type":"wall_connector","components":{"wall_connectors":[{"din":"1457768-02-G--GEN3"}]}}]}
                """.trimIndent()
                url.contains("/telemetry_history") -> 200 to """
                    {"response":{"time_series":[{"charge_start_time":"2026-11-15T20:00:00-08:00","charge_stop_time":"2026-11-15T21:00:00-08:00","charge_energy_imported":8000,"din":"1457768-02-G--GEN3","vin":"5YJ3E1EA1PF000001"}]}}
                """.trimIndent()
                url.endsWith("/api/1/vehicles") -> 200 to """{"response":[{"id":1,"vin":"5YJ3E1EA1PF000001","state":"online"}]}"""
                url.contains("/vehicle_data?") -> 200 to """
                    {"response":{"vehicle_state":{"odometer":16000.0},"charge_state":{"charging_state":"Charging","charge_energy_added":5.5,"fast_charger_present":false},"drive_state":{"latitude":42.3314,"longitude":-83.0458}}}
                """.trimIndent()
                url.contains("/api/1/dx/charging/history") -> 200 to """
                    {"response":{"data":[{"sessionId":"sc_pub","vin":"5YJ3E1EA1PF000001","siteLocationName":"Pub SC","chargeStartDateTime":"2026-11-28T10:00:00Z","chargeStopDateTime":"2026-11-28T10:20:00Z","fees":[{"feeType":"CHARGING","uom":"kwh","usageBase":15.0,"netDue":6.0}]}],"hasMore":false}}
                """.trimIndent()
                url.contains("iam.smartcar.com/oauth2/token") -> 200 to """{"access_token":"sc_v3_tok","expires_in":3600}"""
                url.endsWith("/v3/connections") -> 200 to """{"data":[{"id":"conn_1","attributes":{"vehicleId":"veh_1","userId":"usr_1"}}]}"""
                url.contains("charge-chargerecords") -> 200 to """
                    {"data":{"attributes":{"body":{"values":[{"id":"sc_dc_1","chargingType":"DC","isPublicCharger":true,"startTime":"2026-11-28T12:00:00Z","endTime":"2026-11-28T12:30:00Z","energyAdded":20.0,"cost":{"energyAmount":9.0},"location":{"name":"EA Station"}}]}}}}
                """.trimIndent()
                else -> error("Unexpected URL: $url")
            }
        }
        val syncService = OdometerSyncService(prefs, carDao, FakeOdometerLogDao(), chargingDao, client)
        val toasts = Channel<String>(Channel.UNLIMITED)
        val controller = createController(prefs, carDao, syncService, toasts = toasts)

        controller.syncWallConnectorCharging()
        assertTrue(awaitToast(toasts).contains("Synced 1 Wall Connector session (+8.0 kWh)"))

        controller.syncWorkCharging()
        assertTrue(awaitToast(toasts).contains("Logged work charge: 5.5 kWh (Free · GPS verified)"))

        controller.syncPublicCharging()
        val publicMsg = awaitToast(toasts)
        assertTrue(publicMsg.contains("Supercharger"))
        assertTrue(publicMsg.contains("Smartcar"))

        controller.syncCarOdometer(teslaCar, forceWake = false)
        assertTrue(awaitToast(toasts).contains("16,000 mi"))
    }
}
