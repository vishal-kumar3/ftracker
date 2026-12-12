package com.ftracker.mobile.feature.transactions.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "captured_alerts",
    indices = [Index(value = ["fingerprint"], unique = true)]
)
data class CapturedAlertEntity(
    @PrimaryKey val id: String,
    val fingerprint: String,
    val notificationKey: String,
    val sourcePackage: String,
    val title: String,
    val text: String,
    val normalizedText: String,
    val postedAtEpochMs: Long,
    val firstSeenAtEpochMs: Long,
    val lastSeenAtEpochMs: Long,
    val parserVersion: Int,
    val hasParsedTransaction: Boolean,
    val dismissedAtEpochMs: Long? = null,
    val channelKind: String? = null,
    val senderId: String? = null,
    val subText: String? = null,
    @ColumnInfo(defaultValue = "0") val isGroupSummary: Boolean = false,
    val matchedPatternId: String? = null,
    val parseReasons: String? = null,
    @ColumnInfo(defaultValue = "0") val isNoise: Boolean = false,
    val noiseReason: String? = null
)
