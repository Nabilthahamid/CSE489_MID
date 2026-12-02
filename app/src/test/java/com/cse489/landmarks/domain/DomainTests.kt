package com.cse489.landmarks.domain

import com.cse489.landmarks.data.local.LandmarkEntity
import com.cse489.landmarks.data.remote.LandmarkDto
import com.cse489.landmarks.util.ImageMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScoreColorsTest {
    @Test fun lowestScoreIsRed() = assertEquals(ScoreColors.RED, ScoreColors.colorForScore(10.0, 10.0, 50.0))

    @Test fun highestScoreIsGreen() = assertEquals(ScoreColors.GREEN, ScoreColors.colorForScore(50.0, 10.0, 50.0))

    @Test fun midpointIsYellow() = assertEquals(ScoreColors.YELLOW, ScoreColors.colorForScore(30.0, 10.0, 50.0))

    @Test fun fractionIsClampedToRange() {
        assertEquals(0f, ScoreColors.fraction(-5.0, 0.0, 10.0), 0f)
        assertEquals(1f, ScoreColors.fraction(99.0, 0.0, 10.0), 0f)
    }

    @Test fun equalScoresDoNotDivideByZero() {
        assertEquals(0.5f, ScoreColors.fraction(7.0, 7.0, 7.0), 0f)
        assertEquals(ScoreColors.YELLOW, ScoreColors.colorForScore(7.0, 7.0, 7.0))
    }

    @Test fun nanScoreFallsBackToMiddle() = assertEquals(0.5f, ScoreColors.fraction(Double.NaN, 0.0, 1.0), 0f)

    @Test fun colorMovesFromRedTowardGreenMonotonically() {
        // Green channel rises from red (0x2F) to yellow (0xC0) across the first half.
        fun green(f: Float) = (ScoreColors.colorFor(f) ushr 8) and 0xFF
        assertTrue(green(0.1f) < green(0.3f))
        assertTrue(green(0.3f) < green(0.5f))
    }
}

class ListOptionsTest {
    private fun l(id: Long, title: String, score: Double) =
        LandmarkEntity(id, title, 0.0, 0.0, null, 0, null, score)

    private val data = listOf(l(1, "B", 10.0), l(2, "A", 30.0), l(3, "C", 20.0), l(4, "D", 5.0))

    @Test fun sortsDescendingByScore() =
        assertEquals(listOf(2L, 3L, 1L, 4L), data.applyListOptions(0.0, SortOrder.SCORE_DESC).map { it.id })

    @Test fun sortsAscendingByScore() =
        assertEquals(listOf(4L, 1L, 3L, 2L), data.applyListOptions(0.0, SortOrder.SCORE_ASC).map { it.id })

    @Test fun filtersByMinimumScoreInclusive() =
        assertEquals(listOf(2L, 3L), data.applyListOptions(20.0, SortOrder.SCORE_DESC).map { it.id })

    @Test fun filterAboveEverythingGivesEmptyList() =
        assertTrue(data.applyListOptions(1000.0, SortOrder.SCORE_DESC).isEmpty())

    @Test fun tiesAreBrokenByTitle() {
        val tied = listOf(l(1, "beta", 5.0), l(2, "Alpha", 5.0))
        assertEquals(listOf(2L, 1L), tied.applyListOptions(0.0, SortOrder.SCORE_DESC).map { it.id })
    }

    @Test fun emptyInputIsFine() = assertTrue(emptyList<LandmarkEntity>().applyListOptions(0.0, SortOrder.SCORE_ASC).isEmpty())
}

class MappingTest {
    @Test fun validDtoMapsToEntity() {
        val e = LandmarkDto(id = 3, title = "Cox", lat = 21.4, lon = 92.0, image = "uploads/a.jpg", score = 4.5, visitCount = 2).toEntityOrNull()
        assertNotNull(e)
        assertEquals("Cox", e!!.title)
        assertEquals(4.5, e.score, 0.0)
    }

    @Test fun inactiveRowsAreDropped() = assertNull(LandmarkDto(id = 1, lat = 1.0, lon = 1.0, isActive = 0).toEntityOrNull())

    @Test fun rowsWithoutIdOrCoordinatesAreDropped() {
        assertNull(LandmarkDto(id = null, lat = 1.0, lon = 1.0).toEntityOrNull())
        assertNull(LandmarkDto(id = 1, lat = null, lon = 1.0).toEntityOrNull())
        assertNull(LandmarkDto(id = 1, lat = 95.0, lon = 1.0).toEntityOrNull())
    }

    @Test fun missingOptionalFieldsGetDefaults() {
        val e = LandmarkDto(id = 1, lat = 1.0, lon = 1.0, title = " ").toEntityOrNull()!!
        assertEquals("Untitled landmark", e.title)
        assertEquals(0.0, e.score, 0.0)
        assertNull(e.imagePath)
        assertEquals(0, e.visitCount)
    }

    @Test fun imageUrlResolvesRelativePaths() {
        val base = "https://x.test/cse489/exm3/"
        assertEquals("https://x.test/cse489/exm3/uploads/1.jpg", imageUrl(base, "uploads/1.jpg"))
        assertEquals("https://x.test/cse489/exm3/uploads/1.jpg", imageUrl(base, "/uploads/1.jpg"))
        assertEquals("https://x.test/cse489/exm3/uploads/a%20b.jpg", imageUrl(base, "uploads/a b.jpg"))
        assertEquals("https://cdn.test/p.png", imageUrl(base, "https://cdn.test/p.png"))
    }

    @Test fun imageUrlIsNullForBlankOrOddValues() {
        assertNull(imageUrl("https://x.test/", null))
        assertNull(imageUrl("https://x.test/", "   "))
        assertNull(imageUrl("https://x.test/", "null"))
    }

    @Test fun formatsDistances() {
        assertEquals("123.5 m", formatDistance(123.45))
        assertEquals("1.50 km", formatDistance(1500.0))
        assertEquals("—", formatDistance(null))
    }
}

class ValidationTest {
    @Test fun acceptsValidInput() {
        val r = validateLandmarkInput(" Title ", "23.7", "90.4", hasImage = true)
        assertTrue(r is InputValidation.Valid)
        assertEquals("Title", (r as InputValidation.Valid).input.title)
    }

    @Test fun reportsEveryProblem() {
        val r = validateLandmarkInput("", "abc", "200", hasImage = false) as InputValidation.Invalid
        assertNotNull(r.titleError)
        assertNotNull(r.latError)
        assertNotNull(r.lonError)
        assertNotNull(r.imageError)
    }

    @Test fun rejectsOutOfRangeLatitude() {
        val r = validateLandmarkInput("x", "91", "10", true) as InputValidation.Invalid
        assertNotNull(r.latError)
        assertNull(r.lonError)
    }

    @Test fun imageIsRequired() {
        val r = validateLandmarkInput("x", "1", "1", false) as InputValidation.Invalid
        assertNotNull(r.imageError)
    }
}

class ImageMathTest {
    @Test fun smallImagesAreNotSubsampled() = assertEquals(1, ImageMath.sampleSize(800, 600, 1280))

    @Test fun largeImagesUsePowerOfTwoSamples() {
        assertEquals(2, ImageMath.sampleSize(4000, 3000, 1280)) // 4000/2 = 2000 >= 1280, /4 = 1000 < 1280
        assertEquals(4, ImageMath.sampleSize(6000, 4000, 1280))
    }

    @Test fun invalidDimensionsAreSafe() = assertEquals(1, ImageMath.sampleSize(0, 0, 1280))
}
