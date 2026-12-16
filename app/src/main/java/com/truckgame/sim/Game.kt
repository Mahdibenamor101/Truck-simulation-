package com.truckgame.sim

import android.content.SharedPreferences
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

const val PLAYER_R = 1.25f
private val TRACTOR_OFFS = floatArrayOf(-0.9f, 1.6f, 4.1f)
private val TRAILER_OFFS = floatArrayOf(-0.4f, -3.3f, -6.2f, -9.1f, -11.6f)

class CargoType(
    val name: String,
    val massMin: Float,
    val massMax: Float,
    val rate: Float,
    val fragile: Float,
    val color: Int
)

val CARGO = listOf(
    CargoType("Steel Coils", 18000f, 24000f, 1.0f, 0.2f, col(0xFF90A4AE)),
    CargoType("Fresh Food", 8000f, 14000f, 1.3f, 0.6f, col(0xFF66BB6A)),
    CargoType("Electronics", 5000f, 9000f, 1.6f, 1.0f, col(0xFF42A5F5)),
    CargoType("Lumber", 15000f, 22000f, 0.9f, 0.2f, col(0xFFA1887F)),
    CargoType("Furniture", 6000f, 11000f, 1.2f, 0.7f, col(0xFFFFB74D)),
    CargoType("Chemicals", 12000f, 20000f, 1.5f, 0.8f, col(0xFFFFEE58)),
    CargoType("Machinery", 20000f, 26000f, 1.4f, 0.5f, col(0xFFEF5350)),
    CargoType("Glass", 7000f, 12000f, 1.7f, 1.2f, col(0xFF80DEEA))
)

class Job(
    val from: City,
    val to: City,
    val cargo: String,
    val mass: Float,
    val pay: Int,
    val deadline: Float,
    val fragile: Float,
    val color: Int,
    val distance: Float
) {
    var startDamage = 0f
}

class Game(private val prefs: SharedPreferences) {
    val world = World()
    val truck = Truck()
    val traffic = Traffic(world, 34)

    var money = 3000f
    var timeMin = 8 * 60f
    var job: Job? = null
    var deliveries = 0
    var odometer = 0f

    private val offers = HashMap<Int, List<Job>>()
    private val offerTime = HashMap<Int, Float>()
    private val rng = Random(System.nanoTime())

    // Input (written by the HUD / keyboard / sensors).
    var throttle = 0f
    var brake = 0f
    var steerInput = 0f
    @Volatile var tiltValue = 0f
    var keyUp = false
    var keyDown = false
    var keyLeft = false
    var keyRight = false
    var lights = false
    var horn = false
    var keyHorn = false
    var tiltMode = false
    var soundOn = true
    var camMode = 0

    // UI state.
    var paused = false
    var showMap = false
    var showJobs = false
    var message = ""
    var messageT = 0f
    var currentCity: City? = null
    var inDepot = false
    var inFuel = false
    var offroad = false
    var shake = 0f

    // GPS.
    val route = ArrayList<Road>()
    var routeDist = 0f
    var routeTarget: City? = null
    private var routeTimer = 0f
    private var fuelWarned = false

    val circles = FloatArray(16)
    var nCircles = 0

    // Reversing school.
    var showTraining = false
    var theoryPage = -1
    var lesson: Lesson? = null
    /** 0 = intro screen, 1 = driving, 2 = success, 3 = failed. */
    var lessonState = 0
    var lessonTime = 0f
    var lessonFail = ""
    var lessonsDone = 0
    val bestTimes = FloatArray(LESSONS.size)
    val coach = Coach()
    private var snapshot: FloatArray? = null

    val stopped: Boolean get() = abs(truck.v) < 0.5f
    val modal: Boolean
        get() = paused || showMap || showJobs || showTraining || theoryPage >= 0 ||
            (lesson != null && lessonState != 1)

    fun say(msg: String, time: Float = 3.5f) {
        message = msg
        messageT = time
    }

    private fun computeCircles(): Int {
        val t = truck
        val fx = cos(t.h)
        val fy = sin(t.h)
        var k = 0
        for (off in TRACTOR_OFFS) {
            circles[k++] = t.x + fx * off
            circles[k++] = t.y + fy * off
        }
        val hx = t.hitchX()
        val hy = t.hitchY()
        val tx = cos(t.ta)
        val ty = sin(t.ta)
        for (off in TRAILER_OFFS) {
            circles[k++] = hx + tx * off
            circles[k++] = hy + ty * off
        }
        return k / 2
    }

    private fun truckHitsWorld(): Boolean {
        for (i in 0 until nCircles) if (world.hitCircle(circles[2 * i], circles[2 * i + 1], PLAYER_R)) return true
        return false
    }

    fun update(dt: Float) {
        if (messageT > 0f) messageT -= dt
        if (modal) return

        timeMin += dt

        val thr = max(throttle, if (keyUp) 1f else 0f)
        val brk = max(brake, if (keyDown) 1f else 0f)
        var st = if (tiltMode) tiltValue else steerInput
        if (keyLeft) st = -1f
        if (keyRight) st = 1f

        val t = truck
        val px = t.x
        val py = t.y
        val ph = t.h
        val pta = t.ta

        offroad = !world.isPaved(t.x + cos(t.h) * 2f, t.y + sin(t.h) * 2f)
        nCircles = computeCircles()
        val carsBefore = traffic.hitsPlayer(circles, nCircles)

        val jack = t.step(dt, thr, brk, st, offroad)
        nCircles = computeCircles()

        var hit = truckHitsWorld()
        if (!hit && !carsBefore && traffic.hitsPlayer(circles, nCircles)) hit = true
        if (hit) {
            val impact = abs(t.v)
            t.x = px
            t.y = py
            t.h = ph
            t.ta = pta
            t.v = -t.v * 0.1f
            if (impact > 1.5f && lesson == null) {
                val d = (impact - 1.5f) * 1.6f
                t.damage = min(100f, t.damage + d)
                say("Crash! Damage +${max(1, d.toInt())}%")
                shake = min(1f, impact / 10f)
            }
            nCircles = computeCircles()
        } else {
            odometer += abs(t.v) * dt
        }
        if (jack && abs(t.v) > 1f) {
            t.v *= 0.9f
            if (messageT <= 0f) say("Jackknife! Straighten the trailer.")
        }
        if (offroad && abs(t.v) > 2f) shake = max(shake, 0.12f)
        shake = max(0f, shake - dt * 2f)

        traffic.update(dt, circles, nCircles)

        val les = lesson
        if (les != null) {
            updateLesson(les, dt, jack, st)
            return
        }

        // Zones.
        val fx = cos(t.h)
        val fy = sin(t.h)
        val cx = t.x + fx * 2f
        val cy = t.y + fy * 2f
        val tcx = t.hitchX() - cos(t.ta) * 6f
        val tcy = t.hitchY() - sin(t.ta) * 6f
        val city = world.cityAt(cx, cy)
        currentCity = city
        inDepot = city != null && city.depot.contains(cx, cy) && city.depot.contains(tcx, tcy)
        inFuel = city != null && city.fuel.contains(cx, cy)

        routeTimer -= dt
        if (routeTimer <= 0f) {
            updateRoute()
            routeTimer = 0.5f
        }

        if (t.fuel <= 0f && !fuelWarned) {
            say("Out of fuel! Call a tow truck.", 6f)
            fuelWarned = true
        } else if (t.fuel > 0f) {
            fuelWarned = false
        }
    }

    // ---------------------------------------------------------------- reversing school

    fun startLesson(index: Int) {
        if (snapshot == null) {
            snapshot = floatArrayOf(truck.x, truck.y, truck.h, truck.ta, truck.fuel, truck.damage, if (truck.reverse) 1f else 0f)
        }
        val les = LESSONS[index]
        lesson = les
        truck.placeAt(les.spawnX, les.spawnY, les.spawnH)
        truck.revMax = 2.8f
        truck.fuel = Truck.FUEL_CAP
        lessonState = 0
        lessonTime = 0f
        lessonFail = ""
        coach.reset(truck)
        route.clear()
        routeTarget = null
        currentCity = null
        inDepot = false
        inFuel = false
        showTraining = false
        paused = false
        theoryPage = -1
        nCircles = computeCircles()
    }

    fun beginLessonDriving() {
        lessonState = 1
    }

    fun restartLesson() {
        val les = lesson ?: return
        startLesson(LESSONS.indexOf(les))
        lessonState = 1
    }

    fun exitLesson() {
        val snap = snapshot
        lesson = null
        lessonState = 0
        truck.revMax = Truck.REV_MAX
        if (snap != null) {
            truck.placeAt(snap[0], snap[1], snap[2])
            truck.ta = snap[3]
            truck.fuel = snap[4]
            truck.damage = snap[5]
        }
        snapshot = null
        nCircles = computeCircles()
        paused = false
        showTraining = true
        updateRoute()
    }

    private fun updateLesson(les: Lesson, dt: Float, jack: Boolean, steer: Float) {
        lessonTime += dt
        coach.update(truck, les, steer)
        // Left the exercise area?
        for (i in 0 until nCircles) {
            val x = circles[2 * i]
            val y = circles[2 * i + 1]
            var inside = false
            for (a in les.areas) if (a.contains(x, y)) { inside = true; break }
            if (!inside) {
                failLesson("Vous êtes sorti de la zone (les cônes).")
                return
            }
        }
        if (jack) {
            failLesson("Portefeuille ! La remorque s'est pliée à fond (jackknife).")
            return
        }
        val t = truck
        val tx = cos(t.ta)
        val ty = sin(t.ta)
        val fx = t.hitchX() + tx * 1.2f
        val fy = t.hitchY() + ty * 1.2f
        val rx = t.hitchX() - tx * 12.4f
        val ry = t.hitchY() - ty * 12.4f
        val aligned = abs(wrapAngle(t.ta - les.goalTa)) < 0.17f
        if (les.goal.contains(fx, fy) && les.goal.contains(rx, ry) && aligned && abs(t.v) < 0.3f) {
            lessonState = 2
            val i = LESSONS.indexOf(les)
            lessonsDone = lessonsDone or (1 shl i)
            if (bestTimes[i] <= 0f || lessonTime < bestTimes[i]) bestTimes[i] = lessonTime
            save()
        }
    }

    private fun failLesson(reason: String) {
        lessonFail = reason
        lessonState = 3
        truck.v = 0f
    }

    fun updateRoute() {
        val target = job?.to ?: world.nearestCity(truck.x, truck.y)
        routeTarget = target
        route.clear()
        val n = world.cities.size
        val start = FloatArray(n) { Float.MAX_VALUE }
        val cc = currentCity
        var onRoad: Road? = null
        var extra = 0f
        if (cc != null) {
            start[cc.id] = 0f
        } else {
            val d = world.nearestRoad(truck.x, truck.y)
            val r = world.qRoad ?: return
            onRoad = r
            extra = max(0f, d - ROAD_HALF)
            start[r.a.id] = world.qS
            start[r.b.id] = r.length - world.qS
        }
        val prev = arrayOfNulls<Road>(n)
        routeDist = world.shortest(start, target, prev) + extra
        var node = target
        var guard = 0
        while (guard++ < 20) {
            val r = prev[node.id] ?: break
            route.add(r)
            node = r.other(node)
        }
        if (onRoad != null && !route.contains(onRoad)) route.add(onRoad)
    }

    // ---------------------------------------------------------------- jobs

    private fun genOffers(c: City): List<Job> {
        val list = ArrayList<Job>()
        repeat(3) {
            var to: City
            do { to = world.cities[rng.nextInt(world.cities.size)] } while (to === c)
            val ct = CARGO[rng.nextInt(CARGO.size)]
            val mass = ct.massMin + rng.nextFloat() * (ct.massMax - ct.massMin)
            val dist = world.routeLength(c, to)
            val raw = 300f + dist / 1000f * 650f * ct.rate * (0.8f + mass / 40000f)
            val pay = (raw / 10f).toInt() * 10
            val deadline = timeMin + dist / 12f + 40f
            list.add(Job(c, to, ct.name, mass, pay, deadline, ct.fragile, ct.color, dist))
        }
        return list
    }

    fun offersFor(c: City): List<Job> {
        val t = offerTime[c.id]
        val existing = offers[c.id]
        if (existing == null || t == null || timeMin - t > 180f) {
            val fresh = genOffers(c)
            offers[c.id] = fresh
            offerTime[c.id] = timeMin
            return fresh
        }
        return existing
    }

    fun acceptJob(j: Job) {
        if (job != null) return
        job = j
        j.startDamage = truck.damage
        truck.cargoMass = j.mass
        offers.remove(j.from.id)
        showJobs = false
        say("Loaded ${j.cargo}. Deliver to ${j.to.name} by ${formatTime(j.deadline)}", 5f)
        updateRoute()
    }

    fun abandonPenalty(): Int = (job?.pay ?: 0) / 4

    fun abandonJob() {
        if (job == null) return
        val p = abandonPenalty()
        money -= p
        job = null
        truck.cargoMass = 0f
        say("Job cancelled. Penalty ${formatMoney(p.toFloat())}")
        updateRoute()
    }

    fun deliver() {
        val j = job ?: return
        val city = currentCity ?: return
        if (j.to !== city || !inDepot || !stopped) return
        val dmgTaken = max(0f, truck.damage - j.startDamage)
        val cargoDamage = min(100f, dmgTaken * j.fragile * 1.5f)
        var pay = j.pay * (1f - cargoDamage / 100f)
        val late = timeMin > j.deadline
        if (late) pay *= 0.6f
        money += pay
        deliveries++
        job = null
        truck.cargoMass = 0f
        offers.remove(city.id)
        val sb = StringBuilder("Delivered! +${formatMoney(pay)}")
        if (cargoDamage >= 1f) sb.append("  (cargo damage ${cargoDamage.toInt()}%)")
        if (late) sb.append("  (late -40%)")
        say(sb.toString(), 5f)
        updateRoute()
    }

    fun refuelCost(): Int = ((Truck.FUEL_CAP - truck.fuel) * 1.4f).toInt()

    fun refuel() {
        val liters = Truck.FUEL_CAP - truck.fuel
        if (liters < 1f) return
        val affordable = min(liters, max(0f, money) / 1.4f)
        if (affordable < 1f) {
            say("Not enough money for fuel")
            return
        }
        truck.fuel += affordable
        money -= affordable * 1.4f
        say("Refueled ${affordable.toInt()} L")
    }

    fun repairCost(): Int = (truck.damage * 35f).toInt()

    fun repair() {
        if (truck.damage < 0.5f) return
        val affordable = min(truck.damage, max(0f, money) / 35f)
        if (affordable < 0.5f) {
            say("Not enough money for repairs")
            return
        }
        truck.damage -= affordable
        money -= affordable * 35f
        say("Truck repaired")
    }

    val towCost = 600

    fun tow() {
        val c = world.nearestCity(truck.x, truck.y)
        money -= towCost
        spawnAt(c)
        truck.fuel = max(truck.fuel, 80f)
        truck.damage = min(truck.damage, 80f)
        paused = false
        say("Towed to ${c.name}. -${formatMoney(towCost.toFloat())}", 5f)
        updateRoute()
    }

    private fun spawnAt(c: City) {
        truck.placeAt(c.x - 30f, c.y - 65f, 0f)
        nCircles = computeCircles()
    }

    fun toggleReverse() {
        if (!stopped && abs(truck.v) > 1.5f) {
            say("Stop the truck before changing direction")
            return
        }
        truck.reverse = !truck.reverse
    }

    // ---------------------------------------------------------------- save

    fun newGame() {
        lesson = null
        snapshot = null
        lessonState = 0
        truck.revMax = Truck.REV_MAX
        money = 3000f
        timeMin = 8 * 60f
        job = null
        deliveries = 0
        odometer = 0f
        offers.clear()
        offerTime.clear()
        truck.fuel = Truck.FUEL_CAP
        truck.damage = 0f
        truck.cargoMass = 0f
        spawnAt(world.cities[0])
        paused = false
        showJobs = false
        showMap = false
        say("Welcome! Drive into the yellow DEPOT to pick a job.", 6f)
        updateRoute()
    }

    fun save() {
        val e = prefs.edit()
        e.putFloat("money", money)
        e.putFloat("time", timeMin)
        // During a lesson, save the free-roam position instead of the yard.
        val snap = snapshot
        e.putFloat("x", snap?.get(0) ?: truck.x)
        e.putFloat("y", snap?.get(1) ?: truck.y)
        e.putFloat("h", snap?.get(2) ?: truck.h)
        e.putFloat("ta", snap?.get(3) ?: truck.ta)
        e.putFloat("fuel", snap?.get(4) ?: truck.fuel)
        e.putFloat("damage", snap?.get(5) ?: truck.damage)
        e.putInt("lessonsDone", lessonsDone)
        for (i in bestTimes.indices) e.putFloat("best$i", bestTimes[i])
        e.putInt("deliveries", deliveries)
        e.putFloat("odo", odometer)
        e.putBoolean("tilt", tiltMode)
        e.putBoolean("sound", soundOn)
        e.putInt("cam", camMode)
        val j = job
        if (j != null) {
            e.putInt("jFrom", j.from.id)
            e.putInt("jTo", j.to.id)
            e.putString("jCargo", j.cargo)
            e.putFloat("jMass", j.mass)
            e.putInt("jPay", j.pay)
            e.putFloat("jDead", j.deadline)
            e.putFloat("jFrag", j.fragile)
            e.putInt("jColor", j.color)
            e.putFloat("jDist", j.distance)
            e.putFloat("jDmg", j.startDamage)
        } else {
            e.remove("jFrom")
        }
        e.apply()
    }

    fun load() {
        if (!prefs.contains("money")) {
            newGame()
            return
        }
        money = prefs.getFloat("money", 3000f)
        timeMin = prefs.getFloat("time", 480f)
        truck.placeAt(prefs.getFloat("x", 0f), prefs.getFloat("y", 0f), prefs.getFloat("h", 0f))
        truck.ta = prefs.getFloat("ta", truck.h)
        truck.fuel = prefs.getFloat("fuel", Truck.FUEL_CAP)
        truck.damage = prefs.getFloat("damage", 0f)
        deliveries = prefs.getInt("deliveries", 0)
        odometer = prefs.getFloat("odo", 0f)
        tiltMode = prefs.getBoolean("tilt", false)
        soundOn = prefs.getBoolean("sound", true)
        camMode = prefs.getInt("cam", 0)
        lessonsDone = prefs.getInt("lessonsDone", 0)
        for (i in bestTimes.indices) bestTimes[i] = prefs.getFloat("best$i", 0f)
        if (prefs.contains("jFrom")) {
            val n = world.cities.size
            val from = prefs.getInt("jFrom", 0).coerceIn(0, n - 1)
            val to = prefs.getInt("jTo", 1).coerceIn(0, n - 1)
            val j = Job(
                world.cities[from], world.cities[to],
                prefs.getString("jCargo", "Cargo") ?: "Cargo",
                prefs.getFloat("jMass", 10000f),
                prefs.getInt("jPay", 1000),
                prefs.getFloat("jDead", timeMin + 120f),
                prefs.getFloat("jFrag", 0.5f),
                prefs.getInt("jColor", col(0xFF90A4AE)),
                prefs.getFloat("jDist", 1000f)
            )
            j.startDamage = prefs.getFloat("jDmg", 0f)
            job = j
            truck.cargoMass = j.mass
        }
        // If the saved spot is blocked (should not happen), go back to a city.
        nCircles = computeCircles()
        if (truckHitsWorld()) spawnAt(world.nearestCity(truck.x, truck.y))
        updateRoute()
    }
}
