package com.example.roadintelligence.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationQualityValidatorTest {

    @Test
    fun validate_validCoordinatesAndAccuracy_returnsValid() {
        val result = LocationQualityValidator.validate(
            latitude = 37.7749,
            longitude = -122.4194,
            horizontalAccuracyMeters = 4.2f,
            elapsedRealtimeNs = 10_000_000_000L,
            currentElapsedRealtimeNs = 10_500_000_000L // 500ms old
        )

        assertEquals(LocationQualityValidator.ValidationResult.Valid, result)
    }

    @Test
    fun validate_nullIslandCoordinates_returnsRejected() {
        val result = LocationQualityValidator.validate(
            latitude = 0.0,
            longitude = 0.0,
            horizontalAccuracyMeters = 3.0f,
            elapsedRealtimeNs = 10_000_000_000L,
            currentElapsedRealtimeNs = 10_000_000_000L
        )

        assertTrue(result is LocationQualityValidator.ValidationResult.Rejected)
    }

    @Test
    fun validate_latitudeOutOfRange_returnsRejected() {
        val result = LocationQualityValidator.validate(
            latitude = 92.5,
            longitude = 50.0,
            horizontalAccuracyMeters = 3.0f,
            elapsedRealtimeNs = 10_000_000_000L,
            currentElapsedRealtimeNs = 10_000_000_000L
        )

        assertTrue(result is LocationQualityValidator.ValidationResult.Rejected)
    }

    @Test
    fun validate_staleFix_returnsDegraded() {
        val result = LocationQualityValidator.validate(
            latitude = 12.9716,
            longitude = 77.5946,
            horizontalAccuracyMeters = 5.0f,
            elapsedRealtimeNs = 10_000_000_000L,
            currentElapsedRealtimeNs = 16_000_000_000L // 6,000ms old (threshold 5s)
        )

        assertTrue(result is LocationQualityValidator.ValidationResult.Degraded)
    }

    @Test
    fun validate_poorHorizontalAccuracy_returnsDegraded() {
        val result = LocationQualityValidator.validate(
            latitude = 12.9716,
            longitude = 77.5946,
            horizontalAccuracyMeters = 75.0f, // threshold 50m
            elapsedRealtimeNs = 10_000_000_000L,
            currentElapsedRealtimeNs = 10_100_000_000L
        )

        assertTrue(result is LocationQualityValidator.ValidationResult.Degraded)
    }
}
