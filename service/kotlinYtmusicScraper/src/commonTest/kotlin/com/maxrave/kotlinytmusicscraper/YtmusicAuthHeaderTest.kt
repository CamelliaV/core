package com.maxrave.kotlinytmusicscraper

import com.maxrave.kotlinytmusicscraper.utils.parseCookieString
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class YtmusicAuthHeaderTest {
    @Test
    fun sapisidHashUsesEpochSeconds() {
        val header =
            sapisidAuthorizationHeader(
                cookieMap = mapOf("SAPISID" to "sapisid-cookie"),
                epochSeconds = 1_780_816_913L,
            )

        assertNotNull(header)
        assertTrue(header.startsWith("SAPISIDHASH 1780816913_"))
    }

    @Test
    fun sapisidHashCanUseSecurePapisidWhenSapisidIsMissing() {
        val header =
            sapisidAuthorizationHeader(
                cookieMap = mapOf("__Secure-3PAPISID" to "secure-cookie"),
                epochSeconds = 1_780_816_913L,
            )

        assertNotNull(header)
        assertTrue(header.startsWith("SAPISIDHASH 1780816913_"))
        assertContains(header, "SAPISID3PHASH 1780816913_")
    }

    @Test
    fun sapisidHashIncludesOnePartyAndThreePartySchemes() {
        val header =
            sapisidAuthorizationHeader(
                cookieMap =
                    mapOf(
                        "SAPISID" to "sapisid-cookie",
                        "__Secure-1PAPISID" to "one-party-cookie",
                        "__Secure-3PAPISID" to "three-party-cookie",
                    ),
                epochSeconds = 1_780_816_913L,
            )

        assertNotNull(header)
        assertTrue(header.startsWith("SAPISIDHASH 1780816913_"))
        assertContains(header, "SAPISID1PHASH 1780816913_")
        assertContains(header, "SAPISID3PHASH 1780816913_")
    }

    @Test
    fun sapisidHashIsAbsentWithoutSapisidCookies() {
        assertEquals(null, sapisidAuthorizationHeader(emptyMap(), 1_780_816_913L))
    }

    @Test
    fun cookieParsingPreservesEqualsInsideValues() {
        assertEquals(
            mapOf(
                "SAPISID" to "sapi-value",
                "LOGIN_INFO" to "base64=value==",
            ),
            parseCookieString("SAPISID=sapi-value; LOGIN_INFO=base64=value=="),
        )
    }
}
