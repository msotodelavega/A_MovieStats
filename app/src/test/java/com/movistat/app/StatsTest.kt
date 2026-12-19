package com.movistat.app

import org.junit.Assert.assertEquals
import org.junit.Test

class StatsTest {
    private fun entry(rating: Int) = MovieEntry(
        Movie(title = "Prueba $rating", year = 2000, rating = rating),
        listOf(Viewing(movieId = 1, dateEpochDay = 18000)),
    )

    @Test
    fun ratingsOutOfRangeDoNotCrash() {
        val s = computeStats(listOf(entry(0), entry(5), entry(10), entry(11), entry(99), entry(-3)), null)
        assertEquals(10, s.ratingBuckets.size)
    }

    @Test
    fun fadPercentMapsToHalfStars() {
        assertEquals(0, FadImport.toRating(null))
        assertEquals(0, FadImport.toRating(0))
        assertEquals(10, FadImport.toRating(100))
        assertEquals(1, FadImport.toRating(1))
    }
}
