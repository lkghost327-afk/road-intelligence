package com.example.roadintelligence.data.local

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Local offline database handling persistence of road hazard events,
 * associated high-frequency sensor observations, and evidence metadata.
 *
 * Implements strict client-generated UUID deduplication and atomic SQLite transactions.
 */
class RoadDatabase(
    context: Context,
    dbName: String = "road_intelligence.db"
) : SQLiteOpenHelper(context, dbName, null, DATABASE_VERSION), RoadEventDao {

    companion object {
        const val DATABASE_VERSION = 3

        // Table: road_events
        const val TABLE_EVENTS = "road_events"
        const val COL_CLIENT_ID = "client_event_id"
        const val COL_SERVER_ID = "server_event_id"
        const val COL_EVENT_TYPE = "event_type"
        const val COL_CONFIDENCE = "confidence"
        const val COL_SEVERITY = "severity"
        const val COL_LAT = "latitude"
        const val COL_LON = "longitude"
        const val COL_GPS_ACCURACY = "gps_accuracy_m"
        const val COL_BEARING = "bearing"
        const val COL_TIMESTAMP = "timestamp_utc_ms"
        const val COL_UPLOAD_STATUS = "upload_status"
        const val COL_RETRY_COUNT = "retry_count"
        const val COL_LAST_ATTEMPT = "last_attempt_utc_ms"
        const val COL_ERROR_MSG = "error_message"
        const val COL_HAS_EVIDENCE = "has_evidence"
        const val COL_EVIDENCE_KEY = "evidence_s3_key"
        const val COL_CREATED_AT = "created_at_utc_ms"
        const val COL_IS_DIAGNOSTIC = "is_diagnostic"
        const val COL_SOURCE_DEVICE = "source_device_id"
        const val COL_V2V_TRANSMITTED = "v2v_transmitted"
        const val COL_V2V_ACKED = "v2v_acked"
        const val COL_V2V_ACK_LATENCY = "v2v_ack_latency_ms"

        // Table: sensor_observations
        const val TABLE_OBSERVATIONS = "sensor_observations"
        const val COL_OBS_ID = "id"
        const val COL_OBS_EVENT_ID = "event_client_id"
        const val COL_OBS_TIMESTAMP = "timestamp_utc_ms"
        const val COL_RAW_ACCEL_X = "raw_accel_x"
        const val COL_RAW_ACCEL_Y = "raw_accel_y"
        const val COL_RAW_ACCEL_Z = "raw_accel_z"
        const val COL_LIN_ACCEL_Z = "linear_accel_z"
        const val COL_GYRO_X = "gyro_x"
        const val COL_GYRO_Y = "gyro_y"
        const val COL_GYRO_Z = "gyro_z"

        // Table: evidence_metadata
        const val TABLE_EVIDENCE = "evidence_metadata"
        const val COL_EVI_EVENT_ID = "event_client_id"
        const val COL_FILE_PATH = "local_file_path"
        const val COL_CONTENT_TYPE = "content_type"
        const val COL_FILE_SIZE = "file_size_bytes"
        const val COL_UPLOAD_URL = "upload_url"
        const val COL_IS_UPLOADED = "is_uploaded_to_minio"

        // Table: v2v_received_warnings
        const val TABLE_V2V_WARNINGS = "v2v_received_warnings"
        const val COL_WARN_MSG_ID = "message_id"
        const val COL_WARN_EVENT_ID = "event_id"
        const val COL_WARN_SENDER_ID = "sender_device_id"
        const val COL_WARN_EVENT_TYPE = "event_type"
        const val COL_WARN_LAT = "latitude"
        const val COL_WARN_LON = "longitude"
        const val COL_WARN_GPS_ACCURACY = "gps_accuracy_m"
        const val COL_WARN_SPEED = "speed_mps"
        const val COL_WARN_COG = "course_over_ground_deg"
        const val COL_WARN_HEADING = "device_heading_deg"
        const val COL_WARN_SEVERITY = "severity"
        const val COL_WARN_CONFIDENCE = "confidence"
        const val COL_WARN_IS_DIAGNOSTIC = "is_diagnostic"
        const val COL_WARN_CREATED_AT = "created_at_utc"
        const val COL_WARN_EXPIRES_AT = "expires_at_utc"
        const val COL_WARN_RECEIVED_AT = "received_at_utc"
        const val COL_WARN_DISTANCE = "distance_meters"
        const val COL_WARN_BEARING = "relative_bearing_deg"
        const val COL_WARN_RELEVANCE = "relevance_status"

        // Table: cached_hazards (Phase 2 & Phase 9 offline cache)
        const val TABLE_CACHED_HAZARDS = "cached_hazards"
        const val COL_CH_ID = "hazard_id"
        const val COL_CH_TYPE = "event_type"
        const val COL_CH_LAT = "latitude"
        const val COL_CH_LON = "longitude"
        const val COL_CH_STATUS = "status"
        const val COL_CH_RISK_SCORE = "risk_score"
        const val COL_CH_RISK_CATEGORY = "risk_category"
        const val COL_CH_CONFIDENCE = "confidence"
        const val COL_CH_SEVERITY = "severity"
        const val COL_CH_GPS_UNCERTAINTY = "gps_uncertainty_m"
        const val COL_CH_BEARING = "bearing"
        const val COL_CH_REPORT_COUNT = "report_count"
        const val COL_CH_DEVICE_COUNT = "device_count"
        const val COL_CH_FIRST_SEEN = "first_seen_utc_ms"
        const val COL_CH_LAST_SEEN = "last_seen_utc_ms"
        const val COL_CH_CACHED_AT = "cached_at_utc_ms"
        const val COL_CH_IS_DIAGNOSTIC = "is_diagnostic"
        const val COL_CH_IS_SIMULATED = "is_simulated"
        const val COL_CH_SOURCE = "source"
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_EVENTS (
                $COL_CLIENT_ID TEXT PRIMARY KEY,
                $COL_SERVER_ID TEXT,
                $COL_EVENT_TYPE TEXT NOT NULL,
                $COL_CONFIDENCE REAL NOT NULL,
                $COL_SEVERITY REAL NOT NULL,
                $COL_LAT REAL NOT NULL,
                $COL_LON REAL NOT NULL,
                $COL_GPS_ACCURACY REAL NOT NULL,
                $COL_BEARING REAL,
                $COL_TIMESTAMP INTEGER NOT NULL,
                $COL_UPLOAD_STATUS TEXT NOT NULL,
                $COL_RETRY_COUNT INTEGER NOT NULL DEFAULT 0,
                $COL_LAST_ATTEMPT INTEGER,
                $COL_ERROR_MSG TEXT,
                $COL_HAS_EVIDENCE INTEGER NOT NULL DEFAULT 0,
                $COL_EVIDENCE_KEY TEXT,
                $COL_CREATED_AT INTEGER NOT NULL,
                $COL_IS_DIAGNOSTIC INTEGER NOT NULL DEFAULT 1,
                $COL_SOURCE_DEVICE TEXT NOT NULL DEFAULT 'LOCAL',
                $COL_V2V_TRANSMITTED INTEGER NOT NULL DEFAULT 0,
                $COL_V2V_ACKED INTEGER NOT NULL DEFAULT 0,
                $COL_V2V_ACK_LATENCY INTEGER
            )
            """.trimIndent()
        )

        db.execSQL("CREATE INDEX idx_events_status ON $TABLE_EVENTS($COL_UPLOAD_STATUS)")
        db.execSQL("CREATE INDEX idx_events_time ON $TABLE_EVENTS($COL_TIMESTAMP)")

        db.execSQL(
            """
            CREATE TABLE $TABLE_OBSERVATIONS (
                $COL_OBS_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_OBS_EVENT_ID TEXT NOT NULL,
                $COL_OBS_TIMESTAMP INTEGER NOT NULL,
                $COL_RAW_ACCEL_X REAL NOT NULL,
                $COL_RAW_ACCEL_Y REAL NOT NULL,
                $COL_RAW_ACCEL_Z REAL NOT NULL,
                $COL_LIN_ACCEL_Z REAL NOT NULL,
                $COL_GYRO_X REAL NOT NULL,
                $COL_GYRO_Y REAL NOT NULL,
                $COL_GYRO_Z REAL NOT NULL,
                FOREIGN KEY ($COL_OBS_EVENT_ID) REFERENCES $TABLE_EVENTS($COL_CLIENT_ID) ON DELETE CASCADE
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE $TABLE_EVIDENCE (
                $COL_EVI_EVENT_ID TEXT PRIMARY KEY,
                $COL_FILE_PATH TEXT NOT NULL,
                $COL_CONTENT_TYPE TEXT NOT NULL,
                $COL_FILE_SIZE INTEGER NOT NULL,
                $COL_UPLOAD_URL TEXT,
                $COL_IS_UPLOADED INTEGER NOT NULL DEFAULT 0,
                FOREIGN KEY ($COL_EVI_EVENT_ID) REFERENCES $TABLE_EVENTS($COL_CLIENT_ID) ON DELETE CASCADE
            )
            """.trimIndent()
        )

        createReceivedWarningsTable(db)
        createCachedHazardsTable(db)
    }

    private fun createCachedHazardsTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_CACHED_HAZARDS (
                $COL_CH_ID TEXT PRIMARY KEY,
                $COL_CH_TYPE TEXT NOT NULL,
                $COL_CH_LAT REAL NOT NULL,
                $COL_CH_LON REAL NOT NULL,
                $COL_CH_STATUS TEXT NOT NULL,
                $COL_CH_RISK_SCORE INTEGER,
                $COL_CH_RISK_CATEGORY TEXT,
                $COL_CH_CONFIDENCE REAL NOT NULL,
                $COL_CH_SEVERITY REAL NOT NULL,
                $COL_CH_GPS_UNCERTAINTY REAL NOT NULL,
                $COL_CH_BEARING REAL,
                $COL_CH_REPORT_COUNT INTEGER NOT NULL DEFAULT 1,
                $COL_CH_DEVICE_COUNT INTEGER NOT NULL DEFAULT 1,
                $COL_CH_FIRST_SEEN INTEGER NOT NULL,
                $COL_CH_LAST_SEEN INTEGER NOT NULL,
                $COL_CH_CACHED_AT INTEGER NOT NULL,
                $COL_CH_IS_DIAGNOSTIC INTEGER NOT NULL DEFAULT 0,
                $COL_CH_IS_SIMULATED INTEGER NOT NULL DEFAULT 0,
                $COL_CH_SOURCE TEXT NOT NULL DEFAULT 'CAMERA_AI'
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_ch_pos ON $TABLE_CACHED_HAZARDS($COL_CH_LAT, $COL_CH_LON)")
    }

    private fun createReceivedWarningsTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_V2V_WARNINGS (
                $COL_WARN_MSG_ID TEXT PRIMARY KEY,
                $COL_WARN_EVENT_ID TEXT NOT NULL,
                $COL_WARN_SENDER_ID TEXT NOT NULL,
                $COL_WARN_EVENT_TYPE TEXT NOT NULL,
                $COL_WARN_LAT REAL NOT NULL,
                $COL_WARN_LON REAL NOT NULL,
                $COL_WARN_GPS_ACCURACY REAL NOT NULL,
                $COL_WARN_SPEED REAL NOT NULL,
                $COL_WARN_COG REAL,
                $COL_WARN_HEADING REAL,
                $COL_WARN_SEVERITY REAL NOT NULL,
                $COL_WARN_CONFIDENCE REAL NOT NULL,
                $COL_WARN_IS_DIAGNOSTIC INTEGER NOT NULL DEFAULT 1,
                $COL_WARN_CREATED_AT INTEGER NOT NULL,
                $COL_WARN_EXPIRES_AT INTEGER NOT NULL,
                $COL_WARN_RECEIVED_AT INTEGER NOT NULL,
                $COL_WARN_DISTANCE REAL,
                $COL_WARN_BEARING REAL,
                $COL_WARN_RELEVANCE TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_warn_time ON $TABLE_V2V_WARNINGS($COL_WARN_RECEIVED_AT)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_warn_event ON $TABLE_V2V_WARNINGS($COL_WARN_EVENT_ID)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            try {
                db.execSQL("ALTER TABLE $TABLE_EVENTS ADD COLUMN $COL_IS_DIAGNOSTIC INTEGER NOT NULL DEFAULT 1")
            } catch (_: Exception) {}
            try {
                db.execSQL("ALTER TABLE $TABLE_EVENTS ADD COLUMN $COL_SOURCE_DEVICE TEXT NOT NULL DEFAULT 'LOCAL'")
            } catch (_: Exception) {}
            try {
                db.execSQL("ALTER TABLE $TABLE_EVENTS ADD COLUMN $COL_V2V_TRANSMITTED INTEGER NOT NULL DEFAULT 0")
            } catch (_: Exception) {}
            try {
                db.execSQL("ALTER TABLE $TABLE_EVENTS ADD COLUMN $COL_V2V_ACKED INTEGER NOT NULL DEFAULT 0")
            } catch (_: Exception) {}
            try {
                db.execSQL("ALTER TABLE $TABLE_EVENTS ADD COLUMN $COL_V2V_ACK_LATENCY INTEGER")
            } catch (_: Exception) {}
            createReceivedWarningsTable(db)
        }
        if (oldVersion < 3) {
            createCachedHazardsTable(db)
        }
    }

    override suspend fun insertEvent(event: RoadEventEntity): Boolean = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put(COL_CLIENT_ID, event.clientEventId)
            put(COL_SERVER_ID, event.serverEventId)
            put(COL_EVENT_TYPE, event.eventType)
            put(COL_CONFIDENCE, event.confidence)
            put(COL_SEVERITY, event.severity)
            put(COL_LAT, event.latitude)
            put(COL_LON, event.longitude)
            put(COL_GPS_ACCURACY, event.gpsAccuracyM)
            put(COL_BEARING, event.bearing)
            put(COL_TIMESTAMP, event.timestampUtcMs)
            put(COL_UPLOAD_STATUS, event.uploadStatus.name)
            put(COL_RETRY_COUNT, event.retryCount)
            put(COL_LAST_ATTEMPT, event.lastAttemptUtcMs)
            put(COL_ERROR_MSG, event.errorMessage)
            put(COL_HAS_EVIDENCE, if (event.hasEvidence) 1 else 0)
            put(COL_EVIDENCE_KEY, event.evidenceS3Key)
            put(COL_CREATED_AT, event.createdAtUtcMs)
            put(COL_IS_DIAGNOSTIC, if (event.isDiagnostic) 1 else 0)
            put(COL_SOURCE_DEVICE, event.sourceDeviceId)
            put(COL_V2V_TRANSMITTED, if (event.v2vTransmitted) 1 else 0)
            put(COL_V2V_ACKED, if (event.v2vAcked) 1 else 0)
            put(COL_V2V_ACK_LATENCY, event.v2vAckLatencyMs)
        }

        val rowId = writableDatabase.insertWithOnConflict(
            TABLE_EVENTS,
            null,
            values,
            SQLiteDatabase.CONFLICT_IGNORE // Idempotent deduplication on client_event_id
        )
        rowId != -1L
    }

    override suspend fun getPendingEvents(): List<RoadEventEntity> = withContext(Dispatchers.IO) {
        val list = mutableListOf<RoadEventEntity>()
        val query = "SELECT * FROM $TABLE_EVENTS WHERE $COL_UPLOAD_STATUS IN (?, ?, ?) ORDER BY $COL_TIMESTAMP ASC"
        val cursor = readableDatabase.rawQuery(
            query,
            arrayOf(UploadStatus.PENDING.name, UploadStatus.RETRY_REQUIRED.name, UploadStatus.PERMANENTLY_FAILED.name)
        )
        cursor.use {
            while (it.moveToNext()) {
                list.add(cursorToEventEntity(it))
            }
        }
        list
    }

    override suspend fun getAllEvents(): List<RoadEventEntity> = withContext(Dispatchers.IO) {
        val list = mutableListOf<RoadEventEntity>()
        val cursor = readableDatabase.query(
            TABLE_EVENTS,
            null,
            null,
            null,
            null,
            null,
            "$COL_TIMESTAMP DESC"
        )
        cursor.use {
            while (it.moveToNext()) {
                list.add(cursorToEventEntity(it))
            }
        }
        list
    }

    override suspend fun getEventByClientId(clientId: String): RoadEventEntity? = withContext(Dispatchers.IO) {
        val cursor = readableDatabase.query(
            TABLE_EVENTS,
            null,
            "$COL_CLIENT_ID = ?",
            arrayOf(clientId),
            null,
            null,
            null
        )
        cursor.use {
            if (it.moveToFirst()) cursorToEventEntity(it) else null
        }
    }

    override suspend fun updateUploadStatus(
        clientId: String,
        status: UploadStatus,
        serverEventId: String?,
        errorMessage: String?
    ): Int = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put(COL_UPLOAD_STATUS, status.name)
            put(COL_LAST_ATTEMPT, System.currentTimeMillis())
            if (serverEventId != null) put(COL_SERVER_ID, serverEventId)
            if (errorMessage != null) put(COL_ERROR_MSG, errorMessage)
        }
        writableDatabase.update(TABLE_EVENTS, values, "$COL_CLIENT_ID = ?", arrayOf(clientId))
    }

    override suspend fun incrementRetryCount(
        clientId: String,
        errorMessage: String?,
        maxRetries: Int
    ): UploadStatus = withContext(Dispatchers.IO) {
        val existing = getEventByClientId(clientId) ?: return@withContext UploadStatus.PERMANENTLY_FAILED
        val nextRetry = existing.retryCount + 1
        val newStatus = if (nextRetry >= maxRetries) {
            UploadStatus.PERMANENTLY_FAILED
        } else {
            UploadStatus.RETRY_REQUIRED
        }

        val values = ContentValues().apply {
            put(COL_RETRY_COUNT, nextRetry)
            put(COL_UPLOAD_STATUS, newStatus.name)
            put(COL_LAST_ATTEMPT, System.currentTimeMillis())
            put(COL_ERROR_MSG, errorMessage)
        }

        writableDatabase.update(TABLE_EVENTS, values, "$COL_CLIENT_ID = ?", arrayOf(clientId))
        newStatus
    }

    override suspend fun insertObservations(observations: List<SensorObservationEntity>) = withContext(Dispatchers.IO) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (obs in observations) {
                val values = ContentValues().apply {
                    put(COL_OBS_EVENT_ID, obs.eventClientEventId)
                    put(COL_OBS_TIMESTAMP, obs.timestampUtcMs)
                    put(COL_RAW_ACCEL_X, obs.rawAccelX)
                    put(COL_RAW_ACCEL_Y, obs.rawAccelY)
                    put(COL_RAW_ACCEL_Z, obs.rawAccelZ)
                    put(COL_LIN_ACCEL_Z, obs.linearAccelZ)
                    put(COL_GYRO_X, obs.gyroX)
                    put(COL_GYRO_Y, obs.gyroY)
                    put(COL_GYRO_Z, obs.gyroZ)
                }
                db.insert(TABLE_OBSERVATIONS, null, values)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun getObservationsForEvent(clientId: String): List<SensorObservationEntity> = withContext(Dispatchers.IO) {
        val list = mutableListOf<SensorObservationEntity>()
        val cursor = readableDatabase.query(
            TABLE_OBSERVATIONS,
            null,
            "$COL_OBS_EVENT_ID = ?",
            arrayOf(clientId),
            null,
            null,
            "$COL_OBS_TIMESTAMP ASC"
        )
        cursor.use {
            while (it.moveToNext()) {
                list.add(
                    SensorObservationEntity(
                        id = it.getLong(it.getColumnIndexOrThrow(COL_OBS_ID)),
                        eventClientEventId = it.getString(it.getColumnIndexOrThrow(COL_OBS_EVENT_ID)),
                        timestampUtcMs = it.getLong(it.getColumnIndexOrThrow(COL_OBS_TIMESTAMP)),
                        rawAccelX = it.getFloat(it.getColumnIndexOrThrow(COL_RAW_ACCEL_X)),
                        rawAccelY = it.getFloat(it.getColumnIndexOrThrow(COL_RAW_ACCEL_Y)),
                        rawAccelZ = it.getFloat(it.getColumnIndexOrThrow(COL_RAW_ACCEL_Z)),
                        linearAccelZ = it.getFloat(it.getColumnIndexOrThrow(COL_LIN_ACCEL_Z)),
                        gyroX = it.getFloat(it.getColumnIndexOrThrow(COL_GYRO_X)),
                        gyroY = it.getFloat(it.getColumnIndexOrThrow(COL_GYRO_Y)),
                        gyroZ = it.getFloat(it.getColumnIndexOrThrow(COL_GYRO_Z))
                    )
                )
            }
        }
        list
    }

    override suspend fun updateV2vStatus(
        clientId: String,
        transmitted: Boolean,
        acked: Boolean,
        latencyMs: Long?
    ): Boolean = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put(COL_V2V_TRANSMITTED, if (transmitted) 1 else 0)
            put(COL_V2V_ACKED, if (acked) 1 else 0)
            if (latencyMs != null) put(COL_V2V_ACK_LATENCY, latencyMs)
        }
        val rows = writableDatabase.update(TABLE_EVENTS, values, "$COL_CLIENT_ID = ?", arrayOf(clientId))
        rows > 0
    }

    override suspend fun insertReceivedWarning(warning: V2vReceivedWarningEntity): Boolean = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put(COL_WARN_MSG_ID, warning.messageId)
            put(COL_WARN_EVENT_ID, warning.eventId)
            put(COL_WARN_SENDER_ID, warning.senderDeviceId)
            put(COL_WARN_EVENT_TYPE, warning.eventType)
            put(COL_WARN_LAT, warning.latitude)
            put(COL_WARN_LON, warning.longitude)
            put(COL_WARN_GPS_ACCURACY, warning.gpsAccuracyM)
            put(COL_WARN_SPEED, warning.speedMps)
            put(COL_WARN_COG, warning.courseOverGroundDeg)
            put(COL_WARN_HEADING, warning.deviceHeadingDeg)
            put(COL_WARN_SEVERITY, warning.severity)
            put(COL_WARN_CONFIDENCE, warning.confidence)
            put(COL_WARN_IS_DIAGNOSTIC, if (warning.isDiagnostic) 1 else 0)
            put(COL_WARN_CREATED_AT, warning.createdAtUtc)
            put(COL_WARN_EXPIRES_AT, warning.expiresAtUtc)
            put(COL_WARN_RECEIVED_AT, warning.receivedAtUtc)
            put(COL_WARN_DISTANCE, warning.distanceMeters)
            put(COL_WARN_BEARING, warning.relativeBearingDeg)
            put(COL_WARN_RELEVANCE, warning.relevanceStatus)
        }
        val rowId = writableDatabase.insertWithOnConflict(
            TABLE_V2V_WARNINGS,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE // Idempotent upsert on message_id
        )
        rowId != -1L
    }

    override suspend fun getAllReceivedWarnings(): List<V2vReceivedWarningEntity> = withContext(Dispatchers.IO) {
        val list = mutableListOf<V2vReceivedWarningEntity>()
        val cursor = readableDatabase.query(
            TABLE_V2V_WARNINGS,
            null,
            null,
            null,
            null,
            null,
            "$COL_WARN_RECEIVED_AT DESC"
        )
        cursor.use {
            while (it.moveToNext()) {
                list.add(
                    V2vReceivedWarningEntity(
                        messageId = it.getString(it.getColumnIndexOrThrow(COL_WARN_MSG_ID)),
                        eventId = it.getString(it.getColumnIndexOrThrow(COL_WARN_EVENT_ID)),
                        senderDeviceId = it.getString(it.getColumnIndexOrThrow(COL_WARN_SENDER_ID)),
                        eventType = it.getString(it.getColumnIndexOrThrow(COL_WARN_EVENT_TYPE)),
                        latitude = it.getDouble(it.getColumnIndexOrThrow(COL_WARN_LAT)),
                        longitude = it.getDouble(it.getColumnIndexOrThrow(COL_WARN_LON)),
                        gpsAccuracyM = it.getFloat(it.getColumnIndexOrThrow(COL_WARN_GPS_ACCURACY)),
                        speedMps = it.getFloat(it.getColumnIndexOrThrow(COL_WARN_SPEED)),
                        courseOverGroundDeg = if (it.isNull(it.getColumnIndexOrThrow(COL_WARN_COG))) null else it.getFloat(it.getColumnIndexOrThrow(COL_WARN_COG)),
                        deviceHeadingDeg = if (it.isNull(it.getColumnIndexOrThrow(COL_WARN_HEADING))) null else it.getFloat(it.getColumnIndexOrThrow(COL_WARN_HEADING)),
                        severity = it.getDouble(it.getColumnIndexOrThrow(COL_WARN_SEVERITY)),
                        confidence = it.getDouble(it.getColumnIndexOrThrow(COL_WARN_CONFIDENCE)),
                        isDiagnostic = it.getInt(it.getColumnIndexOrThrow(COL_WARN_IS_DIAGNOSTIC)) == 1,
                        createdAtUtc = it.getLong(it.getColumnIndexOrThrow(COL_WARN_CREATED_AT)),
                        expiresAtUtc = it.getLong(it.getColumnIndexOrThrow(COL_WARN_EXPIRES_AT)),
                        receivedAtUtc = it.getLong(it.getColumnIndexOrThrow(COL_WARN_RECEIVED_AT)),
                        distanceMeters = if (it.isNull(it.getColumnIndexOrThrow(COL_WARN_DISTANCE))) null else it.getDouble(it.getColumnIndexOrThrow(COL_WARN_DISTANCE)),
                        relativeBearingDeg = if (it.isNull(it.getColumnIndexOrThrow(COL_WARN_BEARING))) null else it.getFloat(it.getColumnIndexOrThrow(COL_WARN_BEARING)),
                        relevanceStatus = it.getString(it.getColumnIndexOrThrow(COL_WARN_RELEVANCE))
                    )
                )
            }
        }
        list
    }

    override suspend fun isV2vWarningProcessed(messageId: String, eventId: String): Boolean = withContext(Dispatchers.IO) {
        val cursor = readableDatabase.query(
            TABLE_V2V_WARNINGS,
            arrayOf(COL_WARN_MSG_ID),
            "$COL_WARN_MSG_ID = ? OR $COL_WARN_EVENT_ID = ?",
            arrayOf(messageId, eventId),
            null,
            null,
            null
        )
        cursor.use {
            it.count > 0
        }
    }

    private fun cursorToEventEntity(cursor: Cursor): RoadEventEntity {
        val isDiagIdx = cursor.getColumnIndex(COL_IS_DIAGNOSTIC)
        val srcDevIdx = cursor.getColumnIndex(COL_SOURCE_DEVICE)
        val v2vTxIdx = cursor.getColumnIndex(COL_V2V_TRANSMITTED)
        val v2vAckIdx = cursor.getColumnIndex(COL_V2V_ACKED)
        val v2vLatIdx = cursor.getColumnIndex(COL_V2V_ACK_LATENCY)

        return RoadEventEntity(
            clientEventId = cursor.getString(cursor.getColumnIndexOrThrow(COL_CLIENT_ID)),
            serverEventId = cursor.getString(cursor.getColumnIndexOrThrow(COL_SERVER_ID)),
            eventType = cursor.getString(cursor.getColumnIndexOrThrow(COL_EVENT_TYPE)),
            confidence = cursor.getDouble(cursor.getColumnIndexOrThrow(COL_CONFIDENCE)),
            severity = cursor.getDouble(cursor.getColumnIndexOrThrow(COL_SEVERITY)),
            latitude = cursor.getDouble(cursor.getColumnIndexOrThrow(COL_LAT)),
            longitude = cursor.getDouble(cursor.getColumnIndexOrThrow(COL_LON)),
            gpsAccuracyM = cursor.getFloat(cursor.getColumnIndexOrThrow(COL_GPS_ACCURACY)),
            bearing = if (cursor.isNull(cursor.getColumnIndexOrThrow(COL_BEARING))) null else cursor.getFloat(cursor.getColumnIndexOrThrow(COL_BEARING)),
            timestampUtcMs = cursor.getLong(cursor.getColumnIndexOrThrow(COL_TIMESTAMP)),
            uploadStatus = UploadStatus.valueOf(cursor.getString(cursor.getColumnIndexOrThrow(COL_UPLOAD_STATUS))),
            retryCount = cursor.getInt(cursor.getColumnIndexOrThrow(COL_RETRY_COUNT)),
            lastAttemptUtcMs = if (cursor.isNull(cursor.getColumnIndexOrThrow(COL_LAST_ATTEMPT))) null else cursor.getLong(cursor.getColumnIndexOrThrow(COL_LAST_ATTEMPT)),
            errorMessage = cursor.getString(cursor.getColumnIndexOrThrow(COL_ERROR_MSG)),
            hasEvidence = cursor.getInt(cursor.getColumnIndexOrThrow(COL_HAS_EVIDENCE)) == 1,
            evidenceS3Key = cursor.getString(cursor.getColumnIndexOrThrow(COL_EVIDENCE_KEY)),
            createdAtUtcMs = cursor.getLong(cursor.getColumnIndexOrThrow(COL_CREATED_AT)),
            isDiagnostic = if (isDiagIdx >= 0) cursor.getInt(isDiagIdx) == 1 else true,
            sourceDeviceId = if (srcDevIdx >= 0 && !cursor.isNull(srcDevIdx)) cursor.getString(srcDevIdx) else "LOCAL",
            v2vTransmitted = if (v2vTxIdx >= 0) cursor.getInt(v2vTxIdx) == 1 else false,
            v2vAcked = if (v2vAckIdx >= 0) cursor.getInt(v2vAckIdx) == 1 else false,
            v2vAckLatencyMs = if (v2vLatIdx >= 0 && !cursor.isNull(v2vLatIdx)) cursor.getLong(v2vLatIdx) else null
        )
    }

    // ========================================================================
    // Cached Hazards Operations (Stage 1.8 Offline Map & Ahead Warning Engine)
    // ========================================================================

    suspend fun upsertCachedHazards(hazards: List<CachedHazardEntity>) = withContext(Dispatchers.IO) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (h in hazards) {
                val cv = ContentValues().apply {
                    put(COL_CH_ID, h.hazardId)
                    put(COL_CH_TYPE, h.eventType)
                    put(COL_CH_LAT, h.latitude)
                    put(COL_CH_LON, h.longitude)
                    put(COL_CH_STATUS, h.status)
                    put(COL_CH_RISK_SCORE, h.riskScore)
                    put(COL_CH_RISK_CATEGORY, h.riskCategory)
                    put(COL_CH_CONFIDENCE, h.confidence)
                    put(COL_CH_SEVERITY, h.severity)
                    put(COL_CH_GPS_UNCERTAINTY, h.gpsUncertaintyM)
                    put(COL_CH_BEARING, h.bearing)
                    put(COL_CH_REPORT_COUNT, h.reportCount)
                    put(COL_CH_DEVICE_COUNT, h.deviceCount)
                    put(COL_CH_FIRST_SEEN, h.firstSeenUtcMs)
                    put(COL_CH_LAST_SEEN, h.lastSeenUtcMs)
                    put(COL_CH_CACHED_AT, h.cachedAtUtcMs)
                    put(COL_CH_IS_DIAGNOSTIC, if (h.isDiagnostic) 1 else 0)
                    put(COL_CH_IS_SIMULATED, if (h.isSimulated) 1 else 0)
                    put(COL_CH_SOURCE, h.source)
                }
                db.insertWithOnConflict(TABLE_CACHED_HAZARDS, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    suspend fun getCachedHazardsInBounds(
        minLat: Double, minLon: Double, maxLat: Double, maxLon: Double
    ): List<CachedHazardEntity> = withContext(Dispatchers.IO) {
        val list = mutableListOf<CachedHazardEntity>()
        val cursor = readableDatabase.query(
            TABLE_CACHED_HAZARDS,
            null,
            "$COL_CH_LAT BETWEEN ? AND ? AND $COL_CH_LON BETWEEN ? AND ?",
            arrayOf(minLat.toString(), maxLat.toString(), minLon.toString(), maxLon.toString()),
            null,
            null,
            "$COL_CH_LAST_SEEN DESC"
        )
        cursor.use { c ->
            while (c.moveToNext()) {
                list.add(cursorToCachedHazard(c))
            }
        }
        list
    }

    suspend fun getAllCachedHazards(): List<CachedHazardEntity> = withContext(Dispatchers.IO) {
        val list = mutableListOf<CachedHazardEntity>()
        val cursor = readableDatabase.query(
            TABLE_CACHED_HAZARDS,
            null,
            null,
            null,
            null,
            null,
            "$COL_CH_LAST_SEEN DESC"
        )
        cursor.use { c ->
            while (c.moveToNext()) {
                list.add(cursorToCachedHazard(c))
            }
        }
        list
    }

    private fun cursorToCachedHazard(c: Cursor): CachedHazardEntity {
        return CachedHazardEntity(
            hazardId = c.getString(c.getColumnIndexOrThrow(COL_CH_ID)),
            eventType = c.getString(c.getColumnIndexOrThrow(COL_CH_TYPE)),
            latitude = c.getDouble(c.getColumnIndexOrThrow(COL_CH_LAT)),
            longitude = c.getDouble(c.getColumnIndexOrThrow(COL_CH_LON)),
            status = c.getString(c.getColumnIndexOrThrow(COL_CH_STATUS)),
            riskScore = if (c.isNull(c.getColumnIndexOrThrow(COL_CH_RISK_SCORE))) null else c.getInt(c.getColumnIndexOrThrow(COL_CH_RISK_SCORE)),
            riskCategory = if (c.isNull(c.getColumnIndexOrThrow(COL_CH_RISK_CATEGORY))) null else c.getString(c.getColumnIndexOrThrow(COL_CH_RISK_CATEGORY)),
            confidence = c.getDouble(c.getColumnIndexOrThrow(COL_CH_CONFIDENCE)),
            severity = c.getDouble(c.getColumnIndexOrThrow(COL_CH_SEVERITY)),
            gpsUncertaintyM = c.getFloat(c.getColumnIndexOrThrow(COL_CH_GPS_UNCERTAINTY)),
            bearing = if (c.isNull(c.getColumnIndexOrThrow(COL_CH_BEARING))) null else c.getFloat(c.getColumnIndexOrThrow(COL_CH_BEARING)),
            reportCount = c.getInt(c.getColumnIndexOrThrow(COL_CH_REPORT_COUNT)),
            deviceCount = c.getInt(c.getColumnIndexOrThrow(COL_CH_DEVICE_COUNT)),
            firstSeenUtcMs = c.getLong(c.getColumnIndexOrThrow(COL_CH_FIRST_SEEN)),
            lastSeenUtcMs = c.getLong(c.getColumnIndexOrThrow(COL_CH_LAST_SEEN)),
            cachedAtUtcMs = c.getLong(c.getColumnIndexOrThrow(COL_CH_CACHED_AT)),
            isDiagnostic = c.getInt(c.getColumnIndexOrThrow(COL_CH_IS_DIAGNOSTIC)) == 1,
            isSimulated = c.getInt(c.getColumnIndexOrThrow(COL_CH_IS_SIMULATED)) == 1,
            source = c.getString(c.getColumnIndexOrThrow(COL_CH_SOURCE))
        )
    }
}
