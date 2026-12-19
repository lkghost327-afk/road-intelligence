package com.example.roadintelligence.data.remote

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Url
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json

interface RoadSafetyApi {

    /**
     * Direct single-step event creation for metadata-only events (Deliverable 4 & 5).
     */
    @POST("api/v1/events")
    suspend fun createEventDirect(
        @Body payload: RoadEventCreateDto
    ): Response<RoadEventResponseDto>

    /**
     * Step 1: Request upload endpoint to acquire MinIO pre-signed URL (Deliverable 5 §3).
     */
    @POST("api/v1/events/upload-request")
    suspend fun requestUpload(
        @Body payload: UploadRequestDto
    ): Response<UploadResponseDto>

    /**
     * Step 2: Direct binary upload of evidence media to pre-signed S3/MinIO URL.
     */
    @PUT
    suspend fun uploadEvidenceBinary(
        @Url presignedUrl: String,
        @Body binaryBody: RequestBody
    ): Response<Unit>

    /**
     * Step 3: Finalise event registration once binary upload succeeds.
     */
    @POST("api/v1/events/{event_id}/finalise")
    suspend fun finaliseEvent(
        @Path("event_id") eventId: String,
        @Body payload: RoadEventCreateDto
    ): Response<FinaliseResponseDto>

    /**
     * Register an Android physical or simulated device with the staging backend.
     */
    @POST("api/v1/devices/register")
    suspend fun registerDevice(
        @Body payload: DeviceRegisterDto
    ): Response<DeviceRegisterResponseDto>

    /**
     * Query location-aware road hazards from PostGIS staging database.
     */
    @GET("api/v1/hazards/nearby")
    suspend fun getNearbyHazards(
        @Query("lat") lat: Double,
        @Query("lon") lon: Double,
        @Query("radius_m") radiusM: Int = 1000
    ): Response<List<HazardNearbyDto>>

    /**
     * Query Ahead-of-Vehicle hazards (Phase 4).
     */
    @GET("api/v1/hazards/ahead")
    suspend fun getAheadHazards(
        @Query("lat") lat: Double,
        @Query("lon") lon: Double,
        @Query("heading") heading: Float,
        @Query("speed_mps") speedMps: Float = 0.0f,
        @Query("accuracy_m") accuracyM: Float = 5.0f,
        @Query("lookahead_meters") lookaheadMeters: Float = 1000.0f,
        @Query("corridor_half_width_m") corridorHalfWidthM: Float = 25.0f
    ): Response<AheadHazardsResponseDto>
}

object ApiClientFactory {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = true
    }

    fun create(baseUrl: String): RoadSafetyApi {
        val sanitizedUrl = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"

        val loggingInterceptor = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }

        val okHttpClient = OkHttpClient.Builder()
            .addInterceptor(loggingInterceptor)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()

        val contentType = "application/json".toMediaType()

        return Retrofit.Builder()
            .baseUrl(sanitizedUrl)
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory(contentType))
            .build()
            .create(RoadSafetyApi::class.java)
    }
}
