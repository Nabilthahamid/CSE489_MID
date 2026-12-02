package com.cse489.landmarks.data

import com.cse489.landmarks.data.remote.ApiError
import com.cse489.landmarks.data.remote.ApiJson
import com.cse489.landmarks.data.remote.CreateLandmarkResponse
import com.cse489.landmarks.data.remote.JobStatusResponse
import com.cse489.landmarks.data.remote.LandmarkDto
import com.cse489.landmarks.data.remote.isTransient
import com.cse489.landmarks.data.remote.mapHttpError
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ErrorMappingTest {
    @Test fun http403MapsToInvalidKey() =
        assertEquals(ApiError.InvalidKey, mapHttpError(403, """{"error":"invalid_or_expired_key"}"""))

    @Test fun http404CarriesServerMessage() =
        assertEquals(ApiError.NotFound("job_not_found"), mapHttpError(404, """{"error":"job_not_found"}"""))

    @Test fun otherCodesBecomeHttpErrors() =
        assertEquals(ApiError.Http(500, null), mapHttpError(500, "<html>boom</html>"))

    @Test fun transientClassification() {
        assertTrue(ApiError.Network().isTransient)
        assertTrue(ApiError.Http(503).isTransient)
        assertFalse(ApiError.Http(400).isTransient)
        assertFalse(ApiError.InvalidKey.isTransient)
        assertFalse(ApiError.NotFound().isTransient)
    }
}

class JsonDecodingTest {
    @Test fun toleratesQuotedNumbersNullsAndUnknownKeys() {
        val json = """[{"id":"3","title":"A","lat":"23.7","lon":90.4,"image":null,"is_active":"1","score":"12.5","extra":true,"avg_distance":null}]"""
        val items = ApiJson.decodeFromString(ListSerializer(LandmarkDto.serializer()), json)
        assertEquals(3L, items[0].id)
        assertEquals(23.7, items[0].lat!!, 0.0)
        assertEquals(12.5, items[0].score!!, 0.0)
        assertNull(items[0].image)
        assertNull(items[0].avgDistance)
    }

    @Test fun createResponseIdIsAString() {
        assertEquals("11", ApiJson.decodeFromString<CreateLandmarkResponse>("""{"id":"11"}""").id)
        assertEquals("12", ApiJson.decodeFromString<CreateLandmarkResponse>("""{"id":12}""").id)
    }

    @Test fun jobStatusDone() {
        val r = ApiJson.decodeFromString<JobStatusResponse>("""{"job_id":42,"status":"done","distance":123.45}""")
        assertEquals("done", r.status)
        assertEquals(123.45, r.distance!!, 0.0)
    }

    @Test fun garbageThrowsSerializationException() {
        try {
            ApiJson.decodeFromString<JobStatusResponse>("not json at all {")
            fail("expected SerializationException")
        } catch (_: SerializationException) {
        }
    }
}
