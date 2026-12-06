package de.sags_mit_honig.shared

import de.sags_mit_honig.app.utils.LocationFilter
import de.sags_mit_honig.shared.net.optBoolean
import de.sags_mit_honig.shared.net.optInt
import de.sags_mit_honig.shared.net.optString
import de.sags_mit_honig.shared.net.parseJsonObject
import kotlin.test.Test
import kotlin.test.assertEquals

class JsonUtilsTest {
    private val json = parseJsonObject(
        """{"id":"12","price":350,"ratio":2.9,"title":"Blütenhonig","none":null,"flag":true,"flagStr":"false"}"""
    )

    @Test
    fun optIntReadsNumbersAndNumericStrings() {
        assertEquals(12, json.optInt("id"))
        assertEquals(350, json.optInt("price"))
        assertEquals(2, json.optInt("ratio"))
        assertEquals(999, json.optInt("missing", 999))
    }

    @Test
    fun optStringFallsBackOnNullAndMissing() {
        assertEquals("Blütenhonig", json.optString("title"))
        assertEquals("", json.optString("none"))
        assertEquals("x", json.optString("missing", "x"))
    }

    @Test
    fun optBooleanReadsBooleansAndStrings() {
        assertEquals(true, json.optBoolean("flag"))
        assertEquals(false, json.optBoolean("flagStr", true))
        assertEquals(false, json.optBoolean("price"))
    }

    @Test
    fun locationFilterQuery() {
        assertEquals("", LocationFilter().toQueryParams())
        assertEquals("?radiusKm=25&userPlz=86150", LocationFilter(plz = "86150").toQueryParams())
    }
}

class LoginErrorParsingTest {
    @Test
    fun readsServerErrorMessages() {
        val html = """
            <form><div class="alert alert-danger" role="alert">
                <p>Account ist gesperrt. Zur Entsperrung nehmen Sie bitte Kontakt mit uns auf</p>
                <p>Passwort stimmt nicht</p>
            </div><p>Andere Seite</p></form>
        """
        assertEquals(
            listOf("Account ist gesperrt. Zur Entsperrung nehmen Sie bitte Kontakt mit uns auf", "Passwort stimmt nicht"),
            de.sags_mit_honig.app.utils.AutoLogin.parseLoginErrors(html),
        )
        assertEquals(emptyList<String>(), de.sags_mit_honig.app.utils.AutoLogin.parseLoginErrors("<html>ok</html>"))
    }
}

class SessionCheckerTest {
    private fun state(body: String) = de.sags_mit_honig.app.utils.SessionChecker.sessionStateForBody(body)

    @Test
    fun loggedOutAnswerWith200IsExpired() {
        assertEquals(de.sags_mit_honig.app.utils.SessionState.EXPIRED, state("""{"error":"nicht eingeloggt"}"""))
    }

    @Test
    fun userDataIsValid() {
        assertEquals(de.sags_mit_honig.app.utils.SessionState.VALID, state("""{"id":42,"username":"x"}"""))
    }

    @Test
    fun nonJsonIsNetworkError() {
        assertEquals(de.sags_mit_honig.app.utils.SessionState.NETWORK_ERROR, state("<html>Wartung</html>"))
    }
}
