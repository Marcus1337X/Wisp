package app.wisp.browser

import org.junit.Assert.assertEquals
import org.junit.Test

class AddressTest {
    @Test fun searchEncodesKeywords() {
        assertEquals("https://www.google.com/search?q=Wisp", addressTarget("Wisp"))
        assertEquals("https://www.google.com/search?q=%E5%A4%A9%E6%B0%94+C%2B%2B+%26+%23",
            addressTarget(" 天气 C++ & # "))
    }

    @Test fun addressesAndExplicitProtocolsStayOutOfSearch() {
        for (host in listOf("example.org/a?q=1", "例子.中国", "127.0.0.1:8000", "localhost:8080", "[::1]"))
            assertEquals("https://$host", addressTarget(host))
        for (url in listOf("http://localhost:8000", "https://example.org", "file:///data", "javascript:alert(1)"))
            assertEquals(url, addressTarget(url))
    }
}
