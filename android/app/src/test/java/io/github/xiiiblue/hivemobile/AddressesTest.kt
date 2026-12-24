package io.github.xiiiblue.hivemobile

import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AddressesTest {
    @Test
    fun allowsHttpAndHttpsInBothDebugAndRelease() {
        assertEquals("https://hive.example.com/m/", Addresses.mobile("https://hive.example.com/"))
        assertEquals("https://hive.example.com/m/", Addresses.mobile("hive.example.com"))
        assertEquals("http://10.10.51.8/m/", Addresses.mobile("http://10.10.51.8/"))
        assertEquals("http://10.10.51.8/m/", Addresses.mobile("http://10.10.51.8/m/conversations"))
        assertEquals("http://192.168.33.203:8080/m/", Addresses.mobile("http://192.168.33.203:8080/"))
        assertEquals("http://hive.example.com/m/", Addresses.mobile("http://hive.example.com/"))
        assertEquals("http://localhost:18765/m/", Addresses.mobile("http://localhost:18765/"))
        assertEquals("http://127.0.0.1:18518/m/", Addresses.mobile("http://127.0.0.1:18518/"))
        assertTrue(Addresses.allowed(URI("http://hive-dev.ubuntu08.internal/m/")))
    }

    @Test
    fun rejectsUnsupportedSchemesAndMalformedAddresses() {
        val rejected = listOf(
            "file:///etc/hosts",
            "ftp://10.10.51.8/",
            "javascript:alert(1)",
            "http://user@10.10.51.8/",
            "http://10.10.51.8:0/",
            "https://user:pass@hive.example.com/",
        )
        for (raw in rejected) {
            assertFalse("Expected rejected: $raw", Addresses.allowed(URI(raw)))
        }
    }
}
