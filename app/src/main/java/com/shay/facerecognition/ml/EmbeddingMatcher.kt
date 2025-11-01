package com.shay.facerecognition.ml

import com.shay.facerecognition.data.EmbeddingRecord
import kotlin.math.sqrt

data class MatchResult(val personId: Int, val name: String, val distance: Float)

class EmbeddingMatcher {
    private val entries = mutableListOf<EmbeddingRecord>()

    fun load(entriesList: List<EmbeddingRecord>) {
        entries.clear()
        entries.addAll(entriesList)
    }

    fun match(query: FloatArray, threshold: Float): MatchResult? {
        if (entries.isEmpty()) return null
        var bestName = ""
        var bestId = -1
        var bestDist = Float.MAX_VALUE
        for (e in entries) {
            val d = l2Distance(query, e.vector)
            if (d < bestDist) {
                bestDist = d
                bestName = e.name
                bestId = e.personId
            }
        }
        return if (bestDist <= threshold) MatchResult(bestId, bestName, bestDist) else null
    }

    private fun l2Distance(a: FloatArray, b: FloatArray): Float {
        val n = minOf(a.size, b.size)
        var sum = 0f
        for (i in 0 until n) {
            val diff = a[i] - b[i]
            sum += diff * diff
        }
        return sqrt(sum)
    }
}
