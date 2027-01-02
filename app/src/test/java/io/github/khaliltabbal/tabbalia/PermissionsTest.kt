package io.github.khaliltabbal.tabbalia

import android.app.Application
import android.content.pm.PackageManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PermissionsTest {
    /** A library can add a permission silently: extend this list only after reviewing why. */
    @Test
    fun `the app asks for no permission beyond the reviewed ones`() {
        val context: Application = RuntimeEnvironment.getApplication()
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        assertEquals(REVIEWED, info.requestedPermissions.orEmpty().toSet())
    }

    private companion object {
        val REVIEWED = setOf(
            "android.permission.ACCESS_NETWORK_STATE",
            "android.permission.FOREGROUND_SERVICE",
            "android.permission.FOREGROUND_SERVICE_SYSTEM_EXEMPTED",
            "android.permission.INTERNET",
            "android.permission.POST_NOTIFICATIONS",
            "android.permission.RECEIVE_BOOT_COMPLETED",
            "android.permission.USE_EXACT_ALARM",
            "android.permission.USE_FULL_SCREEN_INTENT",
            "android.permission.VIBRATE",
            "io.github.khaliltabbal.tabbalia.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
        )
    }
}
