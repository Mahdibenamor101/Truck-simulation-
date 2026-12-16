package com.truckgame.sim

import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** The driving-school yard: a closed asphalt area in the south-east corner of the map. */
const val YARD_X = 5420f
const val YARD_Y = 3760f
const val YARD_W = 320f
const val YARD_H = 260f

fun inYard(x: Float, y: Float, margin: Float = 0f) =
    x > YARD_X - margin && x < YARD_X + YARD_W + margin && y > YARD_Y - margin && y < YARD_Y + YARD_H + margin

/**
 * One reversing exercise. Coordinates are in world units; [areas] is the allowed zone
 * (leaving it fails the lesson), [goal] is where the whole trailer must end up, with
 * trailer heading [goalTa]. [waypoints] (x0, y0, x1, y1, ...) is the ideal path of the
 * trailer axle, used by the coach.
 */
class Lesson(
    val number: Int,
    val title: String,
    val objective: String,
    val tips: List<String>,
    val spawnX: Float,
    val spawnY: Float,
    val spawnH: Float,
    val areas: List<RectF>,
    val goal: RectF,
    val goalTa: Float,
    val waypoints: FloatArray
)

private fun r(l: Float, t: Float, rr: Float, b: Float) = RectF(YARD_X + l, YARD_Y + t, YARD_X + rr, YARD_Y + b)
private fun wp(vararg v: Float): FloatArray = FloatArray(v.size) { i -> v[i] + if (i % 2 == 0) YARD_X else YARD_Y }

val LESSONS: List<Lesson> = listOf(
    Lesson(
        1, "Recul en ligne droite",
        "Reculez tout droit et arrêtez la remorque dans le cadre vert.",
        listOf(
            "Passez en R (bouton D/R), puis appuyez doucement sur GAS.",
            "Gardez le volant au centre. Si la remorque penche, tournez le volant DU MÊME CÔTÉ qu'elle pour la redresser.",
            "Faites de petites corrections : la remorque réagit avec un temps de retard."
        ),
        200f + YARD_X, 50f + YARD_Y, 0f,
        listOf(r(60f, 41f, 260f, 59f)),
        r(64f, 46.5f, 90f, 53.5f), 0f,
        wp(30f, 50f)
    ),
    Lesson(
        2, "Décalage vers la droite",
        "Reculez dans la voie de DROITE (8 m à côté) et garez la remorque dans le cadre vert.",
        listOf(
            "Règle d'or : volant à GAUCHE = l'arrière de la remorque part à DROITE.",
            "Donnez un petit coup de volant à gauche, puis dès que la remorque part, suivez-la (volant vers la droite).",
            "Quand la remorque est dans la nouvelle voie, redressez et reculez tout droit."
        ),
        200f + YARD_X, 110f + YARD_Y, 0f,
        listOf(r(50f, 102f, 260f, 126f)),
        r(56f, 114.5f, 84f, 121.5f), 0f,
        wp(125f, 118f, 30f, 118f)
    ),
    Lesson(
        3, "Décalage vers la gauche",
        "Reculez dans la voie de GAUCHE (8 m à côté) et garez la remorque dans le cadre vert.",
        listOf(
            "Volant à DROITE = l'arrière de la remorque part à GAUCHE.",
            "Petit coup de volant à droite, puis suivez la remorque (volant vers la gauche).",
            "Remorque alignée : volant au centre et reculez droit."
        ),
        200f + YARD_X, 165f + YARD_Y, 0f,
        listOf(r(50f, 149f, 260f, 173f)),
        r(56f, 153.5f, 84f, 160.5f), 0f,
        wp(125f, 157f, 30f, 157f)
    ),
    Lesson(
        4, "Mise à quai à 90°",
        "Reculez la remorque dans le quai à votre GAUCHE, jusqu'au cadre vert.",
        listOf(
            "1. Le camion est déjà placé : la remorque a dépassé le quai.",
            "2. Volant à DROITE pour envoyer l'arrière de la remorque vers le quai (à gauche).",
            "3. Dès que la remorque tourne, suivez-la : volant vers la GAUCHE. Gardez un angle de 30 à 45° maximum.",
            "4. Quand la remorque entre droit dans le quai, redressez le camion et reculez droit."
        ),
        152f + YARD_X, 215f + YARD_Y, 0f,
        listOf(r(40f, 195f, 300f, 238f), r(97f, 148f, 113f, 197f)),
        r(100f, 152f, 110f, 180f), PI_F / 2f,
        wp(118f, 207f, 105f, 186f, 105f, 120f)
    )
)

/** Pages of the "how to reverse" theory screen. [diagram] selects the drawing. */
class TheoryPage(val title: String, val lines: List<String>, val diagram: Int)

val THEORY: List<TheoryPage> = listOf(
    TheoryPage(
        "1. Le principe : tout est inversé",
        listOf(
            "En marche arrière, c'est l'arrière de la remorque qui « dirige ».",
            "Elle part TOUJOURS du côté opposé au volant :",
            "• Volant à GAUCHE → l'arrière de la remorque va à DROITE.",
            "• Volant à DROITE → l'arrière de la remorque va à GAUCHE."
        ), 1
    ),
    TheoryPage(
        "2. L'astuce de la main en bas",
        listOf(
            "Imaginez votre main posée en BAS du volant.",
            "Déplacez cette main du côté où vous voulez envoyer la remorque.",
            "Main vers la droite (= volant tourné à gauche) → remorque à droite.",
            "Avec cette astuce, vous n'avez plus besoin de « penser à l'envers »."
        ), 2
    ),
    TheoryPage(
        "3. Redresser : suivez la remorque",
        listOf(
            "Une fois que la remorque tourne, elle continue toute seule à se plier.",
            "Pour l'arrêter, tournez le volant DU MÊME CÔTÉ que la remorque :",
            "le camion « vient se remettre » devant elle.",
            "Remorque et camion alignés → volant au centre."
        ), 3
    ),
    TheoryPage(
        "4. Petit, lent et souvent",
        listOf(
            "Reculez au pas : 3 à 5 km/h suffisent.",
            "Faites de PETITS mouvements de volant et attendez de voir la réaction.",
            "La remorque réagit avec un temps de retard : ne surcorrigez pas.",
            "Regardez l'indicateur d'angle et la remorque fantôme verte (angle conseillé)."
        ), 4
    ),
    TheoryPage(
        "5. Trop d'angle ? Avancez !",
        listOf(
            "Au-delà d'environ 45°, on ne peut plus redresser en reculant :",
            "la remorque se met en « portefeuille » (jackknife).",
            "Solution : passez en D, avancez tout droit quelques mètres,",
            "la remorque se réaligne toute seule, puis recommencez en R."
        ), 5
    ),
    TheoryPage(
        "6. La mise à quai à 90°",
        listOf(
            "1. Dépassez le quai pour que la remorque soit au-delà de l'entrée.",
            "2. Volant à l'OPPOSÉ du quai pour lancer la remorque vers le quai.",
            "3. Dès qu'elle tourne, suivez-la (volant VERS le quai) pour garder 30-45°.",
            "4. Remorque dans l'axe du quai : redressez et reculez tout droit."
        ), 6
    )
)

/**
 * Live reversing instructor. Each frame it works out the trailer angle that would bring
 * the trailer onto the ideal path (pure pursuit on the trailer axle), then the steering
 * that produces that angle, and turns it into a plain-language instruction.
 */
private const val LOOKAHEAD = 16f

class Coach {
    /** Recommended steering input (-1 = full left, 1 = full right). */
    var desiredSteer = 0f
    /** Recommended articulation (rad, + = trailer rear swung to the driver's right). */
    var desiredArt = 0f
    var text = ""
    var detail = ""
    /** 0 = good, 1 = correct something, 2 = warning. */
    var level = 0
    /** Index of the next waypoint (used to draw the remaining path). */
    var waypoint = 0
    private var segment = 0
    private var startX = 0f
    private var startY = 0f

    /** Call when a lesson (re)starts: the path begins at the trailer axle. */
    fun reset(t: Truck) {
        startX = t.hitchX() - cos(t.ta) * Truck.TRAILER_LEN
        startY = t.hitchY() - sin(t.ta) * Truck.TRAILER_LEN
        segment = 0
        waypoint = 0
        desiredSteer = 0f
        desiredArt = 0f
        text = ""
        detail = ""
        level = 0
    }

    fun update(t: Truck, lesson: Lesson, currentSteer: Float) {
        val art = wrapAngle(t.h - t.ta)
        val tx = cos(t.ta)
        val ty = sin(t.ta)
        val ax = t.hitchX() - tx * Truck.TRAILER_LEN
        val ay = t.hitchY() - ty * Truck.TRAILER_LEN
        // Rear direction of the trailer (where it moves when reversing).
        val bx = -tx
        val by = -ty

        // Pure pursuit along the path start -> waypoints: find the closest point on the
        // current segment, then aim LOOKAHEAD metres further along the path.
        val wps = lesson.waypoints
        val count = wps.size / 2 + 1
        fun pxAt(i: Int) = if (i == 0) startX else wps[2 * (i - 1)]
        fun pyAt(i: Int) = if (i == 0) startY else wps[2 * (i - 1) + 1]
        var proj = 0f
        while (true) {
            val x0 = pxAt(segment)
            val y0 = pyAt(segment)
            val sx = pxAt(segment + 1) - x0
            val sy = pyAt(segment + 1) - y0
            val len = hypot(sx, sy).coerceAtLeast(0.01f)
            proj = ((ax - x0) * sx + (ay - y0) * sy) / len
            if (proj > len && segment < count - 2) segment++ else break
        }
        waypoint = segment
        var remaining = LOOKAHEAD + proj.coerceAtLeast(0f)
        var seg = segment
        var px: Float
        var py: Float
        while (true) {
            val x0 = pxAt(seg)
            val y0 = pyAt(seg)
            val sx = pxAt(seg + 1) - x0
            val sy = pyAt(seg + 1) - y0
            val len = hypot(sx, sy).coerceAtLeast(0.01f)
            if (remaining <= len || seg == count - 2) {
                px = x0 + sx / len * remaining
                py = y0 + sy / len * remaining
                break
            }
            remaining -= len
            seg++
        }
        val dx = px - ax
        val dy = py - ay
        val dist = hypot(dx, dy).coerceAtLeast(6f)
        // Angle from the rear direction to the target; + means target is on the driver's right.
        val eRight = -wrapAngle(atan2(dy, dx) - atan2(by, bx))
        val s = clampF(2f * sin(eRight) * Truck.TRAILER_LEN / dist, -0.7f, 0.7f)
        desiredArt = clampF(asin(s), -0.75f, 0.75f)

        // Steering that drives the articulation toward desiredArt (model-based).
        val vRef = if (t.v < -0.5f) t.v else -1.5f
        val speed = abs(vRef)
        val artRateWanted = 1.2f * speed / Truck.TRAILER_LEN * 2f * (desiredArt - art)
        val trailerRate = vRef * sin(art) / Truck.TRAILER_LEN
        val hd = artRateWanted + trailerRate
        val delta = atan(Truck.WHEELBASE * hd / vRef)
        val maxSt = Truck.MAX_STEER / (1f + abs(t.v) / 11f)
        desiredSteer = clampF(delta / maxSt, -1f, 1f)

        buildText(t, art, currentSteer)
    }

    private fun buildText(t: Truck, art: Float, currentSteer: Float) {
        val artDeg = abs(art) * RAD2DEG
        when {
            !t.reverse && artDeg > 15f -> {
                level = 1
                desiredSteer = 0f
                text = "Avancez tout droit pour réaligner la remorque"
                detail = "Volant au centre, avancez quelques mètres, puis repassez en R."
            }
            !t.reverse -> {
                level = 1
                desiredSteer = 0f
                text = "Passez en marche arrière : touchez le bouton D → R"
                detail = "Le camion doit être arrêté pour changer de sens."
            }
            artDeg > 50f -> {
                level = 2
                text = "Trop d'angle ! Passez en D et avancez"
                detail = "Au-delà de 45° la remorque ne se redresse plus en reculant."
            }
            abs(t.v) > 3.2f -> {
                level = 2
                text = "Trop vite ! Relâchez GAS, freinez un peu"
                detail = "Reculez au pas pour avoir le temps de corriger."
            }
            else -> {
                val diff = desiredSteer - currentSteer
                when {
                    diff < -0.18f -> {
                        level = 1
                        text = "Tournez le volant à GAUCHE"
                        detail = if (art < -0.1f && desiredArt > art) "La remorque penche à gauche : suivez-la pour la redresser."
                        else "Volant à gauche = l'arrière de la remorque va vers la DROITE."
                    }
                    diff > 0.18f -> {
                        level = 1
                        text = "Tournez le volant à DROITE"
                        detail = if (art > 0.1f && desiredArt < art) "La remorque penche à droite : suivez-la pour la redresser."
                        else "Volant à droite = l'arrière de la remorque va vers la GAUCHE."
                    }
                    else -> {
                        level = 0
                        text = if (abs(t.v) < 0.3f) "Bien ! Appuyez doucement sur GAS" else "Parfait, gardez le volant comme ça"
                        detail = "La remorque va dans la bonne direction."
                    }
                }
            }
        }
    }
}
