package com.truckgame.sim

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.math.abs
import kotlin.math.atan2

@RunWith(RobolectricTestRunner::class)
class GameSimulationTest {
    private fun newGame(): Game {
        val ctx: Context = RuntimeEnvironment.getApplication()
        val prefs = ctx.getSharedPreferences("test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        return Game(prefs).also { it.load() }
    }

    @Test
    fun truckAcceleratesAndBrakes() {
        val g = newGame()
        g.throttle = 1f
        repeat(120 * 5) { g.update(1f / 120f) }
        assertTrue("truck should be moving", g.truck.speedKmh > 20f)
        g.throttle = 0f
        g.brake = 1f
        repeat(120 * 6) { g.update(1f / 120f) }
        assertEquals(0f, g.truck.v, 0.01f)
    }

    @Test
    fun speedLimiterCapsTopSpeed() {
        val g = newGame()
        val t = g.truck
        val road = g.world.roads[0]
        val p = FloatArray(4)
        road.sample(road.length / 2f, p)
        t.placeAt(p[0], p[1], atan2(p[3], p[2]))
        t.v = 30f
        repeat(120) { t.step(1f / 120f, 1f, 0f, 0f, false) }
        assertTrue(t.v <= 30f)
        repeat(120 * 20) { t.step(1f / 120f, 1f, 0f, 0f, false) }
        assertTrue("governor ~90 km/h", t.speedKmh < 92f)
    }

    @Test
    fun takeAndDeliverJob() {
        val g = newGame()
        val start = g.world.cities[0]
        val offers = g.offersFor(start)
        assertEquals(3, offers.size)
        val job = offers[0]
        g.acceptJob(job)
        assertNotNull(g.job)
        assertTrue(g.truck.cargoMass > 0f)

        val dest = job.to
        g.truck.placeAt(dest.depot.centerX() + 10f, dest.depot.centerY(), 0f)
        g.update(1f / 60f)
        assertTrue(g.inDepot)
        val before = g.money
        g.deliver()
        assertNull(g.job)
        assertTrue(g.money > before)
    }

    @Test
    fun gpsRouteLeadsToDestination() {
        val g = newGame()
        g.update(1f / 60f) // registers that the truck is in Northport
        val dest = g.world.cities[7]
        val job = Job(g.world.cities[0], dest, "Test", 1000f, 1000, 9999f, 0.5f, 0, 1000f)
        g.acceptJob(job)
        g.updateRoute()
        assertTrue(g.route.isNotEmpty())
        assertTrue(g.route.any { it.a === dest || it.b === dest })
        assertTrue(abs(g.routeDist - g.world.routeLength(g.world.cities[0], dest)) < 1f)
    }

    @Test
    fun saveAndLoadRoundTrip() {
        val g = newGame()
        g.money = 12345f
        g.truck.damage = 12f
        g.save()
        val ctx: Context = RuntimeEnvironment.getApplication()
        val g2 = Game(ctx.getSharedPreferences("test", Context.MODE_PRIVATE))
        g2.load()
        assertEquals(12345f, g2.money, 0.01f)
        assertEquals(12f, g2.truck.damage, 0.01f)
    }
}
