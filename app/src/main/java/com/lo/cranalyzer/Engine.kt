package com.lo.cranalyzer

import android.graphics.PointF
import android.graphics.RectF

data class Advice(
    val card: String,
    val placement: PointF,
    val text: String,
    val threatRect: RectF?,
    val color: Int
)

val DEFAULT_DECK = listOf(
    "hog-rider", "musketeer", "ice-golem", "skeleton",
    "ice-spirit", "cannon", "fireball", "the-log"
)

class Engine(private val deck: List<String> = DEFAULT_DECK) {

    private val counters: Map<String, List<String>> = mapOf(
        "giant" to listOf("mini-pekka", "inferno-tower", "cannon", "skeleton"),
        "golem" to listOf("inferno-tower", "mini-pekka", "skeleton", "cannon"),
        "pekka" to listOf("skeleton", "ice-spirit", "cannon", "knight"),
        "mini-pekka" to listOf("skeleton", "ice-spirit", "knight", "goblin"),
        "hog-rider" to listOf("cannon", "skeleton", "ice-spirit", "knight"),
        "balloon" to listOf("musketeer", "wizard", "inferno-tower", "cannon"),
        "wizard" to listOf("knight", "valkyrie", "mini-pekka", "fireball"),
        "musketeer" to listOf("knight", "valkyrie", "mini-pekka", "hog-rider"),
        "skeleton-army" to listOf("fireball", "the-log", "valkyrie", "wizard"),
        "goblin-gang" to listOf("the-log", "fireball", "valkyrie", "knight"),
        "minion-horde" to listOf("arrows", "fireball", "wizard", "musketeer"),
        "knight" to listOf("skeleton", "goblin-gang", "valkyrie", "mini-pekka"),
        "valkyrie" to listOf("knight", "mini-pekka", "musketeer", "skeleton"),
        "cannon" to listOf("hog-rider", "giant", "miner", "fireball"),
        "inferno-tower" to listOf("hog-rider", "miner", "giant", "earthquake"),
        "x-bow" to listOf("knight", "mini-pekka", "miner", "hog-rider"),
        "giant-skeleton" to listOf("mini-pekka", "inferno-tower", "skeleton", "cannon"),
        "royal-giant" to listOf("mini-pekka", "inferno-tower", "cannon", "knight"),
        "lava-hound" to listOf("musketeer", "inferno-tower", "wizard", "cannon")
    )

    fun analyze(threats: List<DetectedThreat>, field: RectF): List<Advice> {
        val out = mutableListOf<Advice>()
        for (t in threats) {
            val answers = counters[t.label] ?: continue
            val card = answers.firstOrNull { it in deck } ?: answers.firstOrNull() ?: continue
            val cx = t.rect.centerX()
            val lane = if (cx < 0.5f) "левая" else "правая"

            val placeX = if (cx < 0.5f) {
                field.left + field.width() * 0.25f
            } else {
                field.right - field.width() * 0.25f
            }
            val placeY = field.top + field.height() * 0.72f

            out.add(
                Advice(
                    card = card,
                    placement = PointF(placeX, placeY),
                    text = "$card → $lane полоса (контр ${t.label})",
                    threatRect = t.rect,
                    color = t.color
                )
            )
        }
        return out.take(3)
    }
}
