package com.example.roadintelligence.data.local

/**
 * Upload transmission status for local road event records.
 * Complies with Deliverable 5 & Deliverable 8 synchronization lifecycle.
 */
enum class UploadStatus {
    PENDING,
    UPLOADING,
    SENT,
    RETRY_REQUIRED,
    PERMANENTLY_FAILED
}
