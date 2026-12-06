package de.sags_mit_honig.shared.net

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject

// ---------------------------------------------------------------------------
// Kleine Helfer im Stil von org.json (optInt, optString, …), damit der
// bestehende Parsing-Code fast 1:1 plattformübergreifend weiterlaufen kann.
// Wie bei org.json werden Zahlen auch aus Strings gelesen ("12" -> 12).
// Unterschied: JSON-null ergibt den Default statt des Textes "null".
// ---------------------------------------------------------------------------

fun parseJsonObject(body: String): JsonObject = Json.parseToJsonElement(body).jsonObject

private fun JsonObject.primitive(key: String): JsonPrimitive? =
    (this[key] as? JsonPrimitive)?.takeUnless { it is JsonNull }

fun JsonObject.optString(key: String, default: String = ""): String =
    primitive(key)?.content ?: default

fun JsonObject.optInt(key: String, default: Int = 0): Int =
    primitive(key)?.let { p -> p.content.toIntOrNull() ?: p.doubleOrNull?.toInt() } ?: default

fun JsonObject.optDouble(key: String, default: Double = 0.0): Double =
    primitive(key)?.doubleOrNull ?: default

fun JsonObject.optBoolean(key: String, default: Boolean = false): Boolean =
    primitive(key)?.let { p -> p.booleanOrNull ?: p.content.lowercase().toBooleanStrictOrNull() } ?: default

fun JsonObject.optJsonArray(key: String): JsonArray? = this[key] as? JsonArray

fun JsonObject.optJsonObject(key: String): JsonObject? = this[key] as? JsonObject

fun JsonElement.asJsonObjectOrNull(): JsonObject? = this as? JsonObject
