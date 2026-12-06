package de.sags_mit_honig.shared.json

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// ---------------------------------------------------------------------------
// Plattformübergreifender Ersatz für org.json (JSONObject/JSONArray) mit der
// Teilmenge der API, die die App nutzt. Damit kann bestehender Parsing-Code
// aus der Android-App nahezu unverändert in das shared-Modul umziehen –
// meist genügt es, den Import von org.json auf dieses Paket umzustellen.
//
// Verhalten wie org.json: Zahlen werden auch aus Strings gelesen ("12" -> 12),
// get…() wirft JSONException, opt…() liefert den Default.
// Abweichung: optString() liefert bei JSON-null den Default statt "null".
// ---------------------------------------------------------------------------

class JSONException(message: String) : Exception(message)

class JSONObject internal constructor(private val map: LinkedHashMap<String, Any?>) {

    constructor() : this(LinkedHashMap())

    /** Wie org.json: Objekt aus einer Map (null-Werte werden ausgelassen). */
    constructor(map: Map<*, *>) : this(
        LinkedHashMap<String, Any?>().also { m -> map.forEach { (k, v) -> if (v != null) m[k.toString()] = checkValue(v) } }
    )

    /** Parst einen JSON-Text; wirft [JSONException], wenn es kein Objekt ist. */
    constructor(json: String) : this(
        (parseElement(json) as? JsonObject ?: throw JSONException("Kein JSON-Objekt")).toMap()
    )

    fun length(): Int = map.size
    fun has(name: String): Boolean = map.containsKey(name)
    fun isNull(name: String): Boolean = map[name].let { it == null || it === NULL }
    fun keys(): Iterator<String> = map.keys.toList().iterator()
    fun remove(name: String): Any? = map.remove(name)

    fun opt(name: String): Any? = map[name]?.takeUnless { it === NULL }

    fun put(name: String, value: Any?): JSONObject {
        if (value == null) map.remove(name) else map[name] = checkValue(value)
        return this
    }

    // ── opt… ────────────────────────────────────────────────────────────────
    fun optString(name: String, fallback: String = ""): String = opt(name)?.let(::stringOf) ?: fallback
    fun optInt(name: String, fallback: Int = 0): Int = toDouble(opt(name))?.toInt() ?: fallback
    fun optLong(name: String, fallback: Long = 0L): Long = toLong(opt(name)) ?: fallback
    fun optDouble(name: String, fallback: Double = Double.NaN): Double = toDouble(opt(name)) ?: fallback
    fun optBoolean(name: String, fallback: Boolean = false): Boolean = toBoolean(opt(name)) ?: fallback
    fun optJSONObject(name: String): JSONObject? = opt(name) as? JSONObject
    fun optJSONArray(name: String): JSONArray? = opt(name) as? JSONArray

    // ── get… (werfen bei fehlendem/falschem Wert) ─────────────────────────
    fun get(name: String): Any = opt(name) ?: throw JSONException("JSONObject[\"$name\"] nicht gefunden")
    fun getString(name: String): String = stringOf(get(name))
    fun getInt(name: String): Int = toDouble(get(name))?.toInt() ?: typeError(name, "int")
    fun getLong(name: String): Long = toLong(get(name)) ?: typeError(name, "long")
    fun getDouble(name: String): Double = toDouble(get(name)) ?: typeError(name, "double")
    fun getBoolean(name: String): Boolean = toBoolean(get(name)) ?: typeError(name, "boolean")
    fun getJSONObject(name: String): JSONObject = get(name) as? JSONObject ?: typeError(name, "JSONObject")
    fun getJSONArray(name: String): JSONArray = get(name) as? JSONArray ?: typeError(name, "JSONArray")

    override fun toString(): String = Json.encodeToString(JsonElement.serializer(), toElement())

    internal fun toElement(): JsonObject = JsonObject(map.mapValues { (_, v) -> elementOf(v) })

    private fun typeError(name: String, type: String): Nothing =
        throw JSONException("JSONObject[\"$name\"] ist kein $type")

    companion object {
        /** Entspricht org.json JSONObject.NULL. */
        val NULL: Any = JsonNullMarker

        /** Setzt einen String in Anführungszeichen und maskiert ihn für JSON. */
        fun quote(string: String?): String = JsonPrimitive(string ?: "").toString()
    }
}

class JSONArray internal constructor(private val list: MutableList<Any?>) {

    constructor() : this(mutableListOf())

    constructor(json: String) : this(
        (parseElement(json) as? JsonArray ?: throw JSONException("Kein JSON-Array")).toList()
    )

    constructor(collection: Collection<*>) : this(collection.map { it?.let(::checkValue) }.toMutableList())

    fun length(): Int = list.size
    fun isNull(index: Int): Boolean = list.getOrNull(index).let { it == null || it === JSONObject.NULL }
    fun opt(index: Int): Any? = list.getOrNull(index)?.takeUnless { it === JSONObject.NULL }

    fun put(value: Any?): JSONArray {
        list += value?.let(::checkValue) ?: JSONObject.NULL
        return this
    }

    fun optString(index: Int, fallback: String = ""): String = opt(index)?.let(::stringOf) ?: fallback
    fun optInt(index: Int, fallback: Int = 0): Int = toDouble(opt(index))?.toInt() ?: fallback
    fun optLong(index: Int, fallback: Long = 0L): Long = toLong(opt(index)) ?: fallback
    fun optDouble(index: Int, fallback: Double = Double.NaN): Double = toDouble(opt(index)) ?: fallback
    fun optBoolean(index: Int, fallback: Boolean = false): Boolean = toBoolean(opt(index)) ?: fallback
    fun optJSONObject(index: Int): JSONObject? = opt(index) as? JSONObject
    fun optJSONArray(index: Int): JSONArray? = opt(index) as? JSONArray

    fun get(index: Int): Any = opt(index) ?: throw JSONException("JSONArray[$index] nicht gefunden")
    fun getString(index: Int): String = stringOf(get(index))
    fun getInt(index: Int): Int = toDouble(get(index))?.toInt() ?: throw JSONException("JSONArray[$index] ist kein int")
    fun getLong(index: Int): Long = toLong(get(index)) ?: throw JSONException("JSONArray[$index] ist kein long")
    fun getDouble(index: Int): Double = toDouble(get(index)) ?: throw JSONException("JSONArray[$index] ist kein double")
    fun getBoolean(index: Int): Boolean = toBoolean(get(index)) ?: throw JSONException("JSONArray[$index] ist kein boolean")
    fun getJSONObject(index: Int): JSONObject = get(index) as? JSONObject ?: throw JSONException("JSONArray[$index] ist kein JSONObject")
    fun getJSONArray(index: Int): JSONArray = get(index) as? JSONArray ?: throw JSONException("JSONArray[$index] ist kein JSONArray")

    override fun toString(): String = Json.encodeToString(JsonElement.serializer(), toElement())

    internal fun toElement(): JsonArray = JsonArray(list.map(::elementOf))
}

// ── intern ──────────────────────────────────────────────────────────────────

private object JsonNullMarker {
    override fun toString() = "null"
}

private fun parseElement(json: String): JsonElement =
    try {
        Json.parseToJsonElement(json)
    } catch (e: Exception) {
        throw JSONException("Ungültiges JSON: ${e.message}")
    }

private fun JsonObject.toMap(): LinkedHashMap<String, Any?> =
    entries.associateTo(LinkedHashMap()) { (k, v) -> k to valueOf(v) }

private fun JsonArray.toList(): MutableList<Any?> = map(::valueOf).toMutableList()

private fun valueOf(element: JsonElement): Any? = when (element) {
    is JsonNull      -> JSONObject.NULL
    is JsonObject    -> JSONObject(element.toMap())
    is JsonArray     -> JSONArray(element.toList())
    is JsonPrimitive -> when {
        element.isString             -> element.content
        element.content == "true"    -> true
        element.content == "false"   -> false
        else -> element.content.toLongOrNull() ?: element.content.toDoubleOrNull() ?: element.content
    }
}

private fun elementOf(value: Any?): JsonElement = when (value) {
    null, JSONObject.NULL -> JsonNull
    is JSONObject  -> value.toElement()
    is JSONArray   -> value.toElement()
    is String      -> JsonPrimitive(value)
    is Boolean     -> JsonPrimitive(value)
    is Number      -> JsonPrimitive(value)
    else           -> JsonPrimitive(value.toString())
}

private fun checkValue(value: Any): Any = when (value) {
    is Collection<*> -> JSONArray(value)
    is Map<*, *>     -> JSONObject().also { o -> value.forEach { (k, v) -> o.put(k.toString(), v) } }
    else             -> value
}

private fun stringOf(value: Any): String = when (value) {
    is Double -> if (value % 1.0 == 0.0 && !value.isInfinite()) value.toLong().toString() else value.toString()
    else      -> value.toString()
}

private fun toDouble(value: Any?): Double? = when (value) {
    is Number -> value.toDouble()
    is String -> value.trim().toDoubleOrNull()
    else      -> null
}

private fun toLong(value: Any?): Long? = when (value) {
    is Number -> value.toLong()
    is String -> value.trim().toLongOrNull() ?: value.trim().toDoubleOrNull()?.toLong()
    else      -> null
}

private fun toBoolean(value: Any?): Boolean? = when (value) {
    is Boolean -> value
    is String  -> when (value.lowercase()) { "true" -> true; "false" -> false; else -> null }
    else       -> null
}
