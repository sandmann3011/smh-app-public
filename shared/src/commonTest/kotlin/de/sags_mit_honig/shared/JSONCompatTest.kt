package de.sags_mit_honig.shared

import de.sags_mit_honig.shared.json.JSONArray
import de.sags_mit_honig.shared.json.JSONException
import de.sags_mit_honig.shared.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JSONCompatTest {
    private val obj = JSONObject(
        """{"id":"12","price":350,"weight":2.5,"name":"Blüte","none":null,"live":true,"liveStr":"TRUE",
           "items":[{"a":1},{"a":2}],"nested":{"x":"y"},"big":12345678901}"""
    )

    @Test
    fun optReadsLikeOrgJson() {
        assertEquals(12, obj.optInt("id"))
        assertEquals(350, obj.optInt("price"))
        assertEquals(2, obj.optInt("weight"))
        assertEquals(2.5, obj.optDouble("weight"))
        assertEquals("350", obj.optString("price"))
        assertEquals("", obj.optString("none"))
        assertEquals("x", obj.optString("missing", "x"))
        assertEquals(true, obj.optBoolean("live"))
        assertEquals(true, obj.optBoolean("liveStr"))
        assertEquals(12345678901L, obj.optLong("big"))
        assertTrue(obj.optDouble("missing").isNaN())
        assertTrue(obj.isNull("none"))
        assertTrue(obj.isNull("missing"))
    }

    @Test
    fun nestedObjectsAndArrays() {
        val items = obj.getJSONArray("items")
        assertEquals(2, items.length())
        assertEquals(2, items.getJSONObject(1).getInt("a"))
        assertEquals("y", obj.getJSONObject("nested").getString("x"))
        assertNull(obj.optJSONArray("nested"))
    }

    @Test
    fun getThrowsOnMissing() {
        assertFailsWith<JSONException> { obj.getString("missing") }
        assertFailsWith<JSONException> { obj.getInt("name") }
        assertFailsWith<JSONException> { JSONObject("kein json") }
    }

    @Test
    fun buildAndSerialize() {
        val json = JSONObject()
            .put("userId", 7)
            .put("text", "Grüße \"Imker\"")
            .put("ok", true)
            .put("list", JSONArray().put(1).put("b"))
            .put("removed", null)
        assertEquals("""{"userId":7,"text":"Grüße \"Imker\"","ok":true,"list":[1,"b"]}""", json.toString())
        assertEquals(""""a\"b"""", JSONObject.quote("a\"b"))
        assertEquals("""{"a":1,"b":"x"}""", JSONObject(mapOf("a" to 1, "b" to "x", "c" to null)).toString())
    }
}
