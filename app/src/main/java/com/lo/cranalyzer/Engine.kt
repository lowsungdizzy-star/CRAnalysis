package com.lo.cranalyzer

import android.graphics.PointF
import android.graphics.RectF

data class DeckCard(val name: String, val roles: Set<String>)

data class Advice(
    val card: String,
    val placement: PointF,     // нормализованные координаты экрана
    val text: String,
    val threatRect: RectF?,
    val color: Int
)

val DEFAULT_DECK = listOf(
    DeckCard("Hog Rider", setOf("wincon", "melee")),
    DeckCard("Musketeer", setOf("ranged", "melee")),
    DeckCard("Ice Golem", setOf("kite", "tank")),
    DeckCard("Skeletons", setOf("swarm", "cheap")),
    DeckCard("Ice Spirit", setOf("swarm", "cycle")),
    DeckCard("Cannon", setOf("building", "kite")),
    DeckCard("Fireball", setOf("spell", "splash")),
    DeckCard("The Log", setOf("spell", "splash"))
)

class Engine(private val deck: List<DeckCard>) {

    private val counters = mapOf(
        ThreatClass.TANK to listOf("kite", "building", "tankkiller"),
        ThreatClass.SWARM to listOf("spell", "splash", "swarm"),
        ThreatClass.RANGED to listOf("melee", "spell"),
        ThreatClass.BUILDING to listOf("spell", "tankkiller", "kite"),
        ThreatClass.WINCON to listOf("building", "kite", "melee")
    )

    fun analyze(threats: List<DetectedThreat>, field: RectF): List<Advice> {
        val out = mutableListOf<Advice>()
        for (t in threats) {
            val roles = counters[t.cls] ?: continue
            val card = deck.firstOrNull { c -> c.roles.any { it in roles } } ?: continue
            val cx = t.rect.centerX()
            val placeX = (0.5f + (cx - 0.5f) * 0.35f)
                .coerceIn(field.left + 0.06f, field.right - 0.06f)
            val placeY = 0.62f
            val side = if (cx < 0.5f) "левая" else "правая"
            val roleName = when (t.cls) {
                ThreatClass.TANK -> "кайт/контр-танк"
                ThreatClass.SWARM -> "сплэш"
                ThreatClass.RANGED -> "ближний бой"
                ThreatClass.BUILDING -> "снос"
                ThreatClass.WINCON -> "защита"
            }
            out.add(
                Advice(
                    card = card.name,
                    placement = PointF(placeX, placeY),
                    text = "${card.name} → $side полоса ($roleName)",
                    threatRect = t.rect,
                    color = t.color
                )
            )
        }
        return out.take(3)
    }
}
