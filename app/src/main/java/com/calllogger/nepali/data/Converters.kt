package com.calllogger.nepali.data

import androidx.room.TypeConverter

class Converters {
    @TypeConverter
    fun fromCallType(value: CallType): String {
        return value.name
    }

    @TypeConverter
    fun toCallType(value: String): CallType {
        return try {
            CallType.valueOf(value)
        } catch (e: Exception) {
            CallType.UNKNOWN
        }
    }
}
