package com.luna.android.update

import java.io.IOException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateTest {
    private val apkUrl = "https://github.com/exiaz/luna-android/releases/download/v1.5.10/luna-release-1.5.10.apk"

    @Test
    fun selectsOnlyANewerStableRelease() {
        assertEquals(AppUpdate("1.5.10", apkUrl), parseAppUpdate(release(), "1.5.9"))
        assertNull(parseAppUpdate(release(), "1.5.10"))
        assertNull(parseAppUpdate(release(), "2.0.0"))
        assertNull(parseAppUpdate(release().put("prerelease", true), "1.5.0"))
        assertNull(parseAppUpdate(release().put("draft", true), "1.5.0"))
    }

    @Test
    fun rejectsOtherAssetsAndLinksOutsideTheOfficialRelease() {
        assertThrows(IOException::class.java) { parseAppUpdate(release(assetName = "luna-debug-1.5.10.apk"), "1.5.0") }
        assertThrows(IOException::class.java) { parseAppUpdate(release(assetUrl = "https://example.org/app.apk"), "1.5.0") }
    }

    @Test
    fun comparesVersionComponentsNumerically() {
        assertTrue(isNewerStableVersion("5.10.0", "5.9.4"))
        assertFalse(isNewerStableVersion("5.5.1", "5.5.1"))
        assertFalse(isNewerStableVersion("5.6.0-beta", "5.5.1"))
    }

    private fun release(
        assetName: String = "luna-release-1.5.10.apk",
        assetUrl: String = apkUrl,
    ) = JSONObject(
        """{"tag_name": "v1.5.10", "assets": [{"name": "$assetName", "browser_download_url": "$assetUrl"}]}""",
    )
}
