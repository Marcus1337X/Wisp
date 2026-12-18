package app.wisp.browser

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class RegionTest {
    @Test fun oneClickOnlySupportsTheSelectedRegions() {
        val supported = "CN JP KR SG MY TH VN ID PH IN TR US CA GB DE TW HK MO".split(" ").toSet()
        assertEquals(supported, oneClickLanguages.keys)
        for ((country, tag) in oneClickLanguages) {
            assertEquals(country, Locale.forLanguageTag(tag).country)
        }
        assertEquals("不在一键配置支持的国家地区列表，无法一键配置", UNSUPPORTED_REGION)
    }
}
