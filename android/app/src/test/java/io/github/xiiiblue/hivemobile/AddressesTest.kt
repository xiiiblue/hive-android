package io.github.xiiiblue.hivemobile

import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AddressesTest {
    @Test
    fun allowsHttpsAndPrivateLanHttpInDebug() {
        assertEquals("https://hive.example.com/m/", Addresses.mobile("https://hive.example.com/"))
        assertEquals("https://hive.example.com/m/", Addresses.mobile("hive.example.com"))

        val lanUrls = listOf(
            "http://10.10.51.8/" to "http://10.10.51.8/m/",
            "http://10.10.51.8/m/conversations" to "http://10.10.51.8/m/",
            "http://192.168.33.203:8080/" to "http://192.168.33.203:8080/m/",
            "http://172.16.0.10/" to "http://172.16.0.10/m/",
            "http://172.31.255.1/" to "http://172.31.255.1/m/",
            "http://localhost:18765/" to "http://localhost:18765/m/",
            "http://127.0.0.1:18518/" to "http://127.0.0.1:18518/m/",
        )
        for ((input, expected) in lanUrls) {
            if (BuildConfig.DEBUG) {
                assertEquals(expected, Addresses.mobile(input))
            } else {
                assertFalse("Release should reject HTTP: $input", Addresses.allowed(URI(input)))
            }
        }
        assertEquals(BuildConfig.DEBUG, Addresses.allowed(URI("http://hive-dev.ubuntu08.internal/m/")))
    }

    @Test
    fun rejectsPublicHttpAndMalformedPrivateAddresses() {
        val rejected = listOf(
            "http://example.com/",
            "http://8.8.8.8/",
            "http://172.15.0.1/",
            "http://172.32.0.1/",
            "http://192.169.1.1/",
            "http://10.01.51.8/",
            "http://10.10.51.256/",
            "http://user@10.10.51.8/",
            "http://10.10.51.8:0/",
        )
        for (raw in rejected) {
            assertFalse("Expected rejected: $raw", Addresses.allowed(URI(raw)))
        }
    }
}
