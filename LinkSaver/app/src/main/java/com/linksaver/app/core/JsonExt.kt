package com.linksaver.app.core

import org.json.JSONArray
import org.json.JSONObject

internal fun JSONObject.stringOrNull(key: String): String? {
    if (!has(key) || isNull(key)) return null
    val value = opt(key)
    val text = when (value) {
        is String -> value
        is Number, is Boolean -> value.toString()
        else -> return null
    }
    return text.trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
}

internal fun JSONObject.longOrNull(key: String): Long? {
    if (!has(key) || isNull(key)) return null
    return when (val value = opt(key)) {
        is Number -> value.toLong()
        is String -> value.trim().toLongOrNull()
        else -> null
    }
}

internal fun JSONObject.intOrNull(key: String): Int? {
    if (!has(key) || isNull(key)) return null
    return when (val value = opt(key)) {
        is Number -> value.toInt()
        is String -> value.trim().toIntOrNull()
        else -> null
    }
}

internal fun JSONObject.objects(key: String): List<JSONObject> {
    return optJSONArray(key)?.objects().orEmpty()
}

internal fun JSONArray.objects(): List<JSONObject> {
    val result = ArrayList<JSONObject>()
    for (i in 0 until length()) {
        val value = opt(i)
        if (value is JSONObject) result.add(value)
    }
    return result
}

internal fun JSONArray.strings(): List<String> {
    val result = ArrayList<String>()
    for (i in 0 until length()) {
        val value = opt(i)
        if (value is String && value.isNotBlank()) result.add(value)
    }
    return result
}
