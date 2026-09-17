package REPLACE_WITH_APP_PACKAGE.health

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle

/**
 * Health Connect requires every app that asks for health permissions to show
 * why, from a link in the permission screen. Android 13 and older reach this
 * through `androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE`; Android 14+
 * through the `ViewPermissionUsageActivity` alias in the manifest fragment.
 *
 * It opens FitLink's privacy policy. The URL is a string resource
 * (`fitlink_health_privacy_policy_url`) because FitLink has no published
 * policy URL yet — Google Play will reject the health declaration without one.
 */
class HealthPermissionsRationaleActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = getString(resources.getIdentifier(
            "fitlink_health_privacy_policy_url", "string", packageName))
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            // No browser: nothing more this screen can do.
        }
        finish()
    }
}
