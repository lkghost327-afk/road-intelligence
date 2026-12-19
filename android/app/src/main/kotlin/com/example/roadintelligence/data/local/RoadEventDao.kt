package com.example.roadintelligence.data.local

interface RoadEventDao {
    suspend fun insertEvent(event: RoadEventEntity): Boolean
    suspend fun getPendingEvents(): List<RoadEventEntity>
    suspend fun getAllEvents(): List<RoadEventEntity>
    suspend fun getEventByClientId(clientId: String): RoadEventEntity?
    suspend fun updateUploadStatus(
        clientId: String,
        status: UploadStatus,
        serverEventId: String? = null,
        errorMessage: String? = null
    ): Int
    suspend fun incrementRetryCount(
        clientId: String,
        errorMessage: String? = null,
        maxRetries: Int = 5
    ): UploadStatus
    suspend fun insertObservations(observations: List<SensorObservationEntity>)
    suspend fun getObservationsForEvent(clientId: String): List<SensorObservationEntity>

    // Direct V2V Local Warnings & Acknowledgements
    suspend fun updateV2vStatus(
        clientId: String,
        transmitted: Boolean,
        acked: Boolean,
        latencyMs: Long? = null
    ): Boolean

    suspend fun insertReceivedWarning(warning: V2vReceivedWarningEntity): Boolean
    suspend fun getAllReceivedWarnings(): List<V2vReceivedWarningEntity>
    suspend fun isV2vWarningProcessed(messageId: String, eventId: String): Boolean
}
