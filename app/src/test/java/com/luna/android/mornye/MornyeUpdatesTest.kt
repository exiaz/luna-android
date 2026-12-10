package com.luna.android.mornye

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MornyeUpdatesTest {
    private val apkUrl = "https://github.com/exiaz/luna-android/releases/download/v1.4.10/luna-sideloadRelease-1.4.10.apk"

    @Test
    fun selectsOnlyANewerStableSideloadRelease() {
        assertEquals(LunaSideloadUpdate("1.4.10", apkUrl), parseLunaSideloadUpdate(release(), "1.4.7"))
        assertNull(parseLunaSideloadUpdate(release(), "1.4.10"))
        assertNull(parseLunaSideloadUpdate(release(), "2.0.0"))
        assertNull(parseLunaSideloadUpdate(release().put("prerelease", true), "1.4.7"))
        assertNull(parseLunaSideloadUpdate(release().put("draft", true), "1.4.7"))
    }

    @Test
    fun ignoresThePlayAssetAndLinksOutsideTheOfficialRelease() {
        assertNull(parseLunaSideloadUpdate(release(assetName = "luna-playRelease-1.4.10.apk"), "1.4.7"))
        assertNull(parseLunaSideloadUpdate(release(assetUrl = "https://example.org/app.apk"), "1.4.7"))
    }

    @Test
    fun comparesUpstreamVersionComponentsNumerically() {
        assertTrue(isNewerStableVersion("5.10.0", "5.9.4"))
        assertFalse(isNewerStableVersion("5.5.1", "5.5.1"))
        assertFalse(isNewerStableVersion("5.6.0-beta", "5.5.1"))
    }

    private fun release(
        assetName: String = "luna-sideloadRelease-1.4.10.apk",
        assetUrl: String = apkUrl,
    ) = JSONObject("""
        {
            "tag_name": "v1.4.10",
            "assets": [{"name": "$assetName", "browser_download_url": "$assetUrl"}]
        }
    """.trimIndent())
}
