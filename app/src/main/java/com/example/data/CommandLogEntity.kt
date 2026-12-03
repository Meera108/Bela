package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "command_logs")
data class CommandLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userInput: String,
    val actionType: String,
    val replyText: String,
    val executionDetail: String,
    val succeeded: Boolean,
    val timestampMillis: Long = System.currentTimeMillis()
)
