// Package is set when the Android project exists — FitLink has no applicationId
// yet, and this file must not invent one. Replace the line below.
package REPLACE_WITH_APP_PACKAGE.health

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.result.ActivityResult
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.getcapacitor.JSArray
import com.getcapacitor.JSObject
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.ActivityCallback
import com.getcapacitor.annotation.CapacitorPlugin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.Period
import java.time.format.DateTimeParseException

/**
 * FitLink's Health Connect access: READ_STEPS and nothing else. Registered to
 * JavaScript as "FitLinkHealth" — the contract is `src/lib/health/nativeBridge.ts`.
 *
 * Not compiled yet: FitLink has no Android project until Capacitor is added.
 * Written against Capacitor 6/7 and androidx.health.connect:connect-client
 * 1.1.x. See native/health/README.md.
 */
@CapacitorPlugin(name = "FitLinkHealth")
class FitLinkHealthPlugin : Plugin() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val readSteps = setOf(HealthPermission.getReadPermission(StepsRecord::class))
    private val permissionContract = PermissionController.createRequestPermissionResultContract()

    private val prefs by lazy {
        context.getSharedPreferences("fitlink_health", Context.MODE_PRIVATE)
    }

    override fun handleOnDestroy() {
        scope.cancel()
    }

    // ── availability & authorization ─────────────────────────────────────

    @PluginMethod
    fun getAvailability(call: PluginCall) {
        call.resolve(JSObject().put("availability", availability()))
    }

    private fun availability(): String = when (HealthConnectClient.getSdkStatus(context, PROVIDER_PACKAGE)) {
        HealthConnectClient.SDK_AVAILABLE -> "available"
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> "update_required"
        // Health Connect needs Android 9 (API 28); below that nothing can be installed.
        else -> if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) "unsupported_os" else "not_installed"
    }

    /**
     * Health Connect reports what is granted, but not whether the user was ever
     * asked. FitLink remembers that it asked (cleared on reinstall, like the
     * grant itself may be), which is what separates "not_determined" from
     * "denied". "revoked" is decided on the JS side from its own record.
     */
    @PluginMethod
    fun getAuthorization(call: PluginCall) {
        if (availability() != "available") return call.reject("Health Connect unavailable", "UNAVAILABLE")
        scope.launch {
            try {
                call.resolve(JSObject().put("authorization", authorization()))
            } catch (e: Exception) {
                call.reject(e.message ?: "authorization check failed", "QUERY_FAILED")
            }
        }
    }

    private suspend fun authorization(): String {
        val granted = client().permissionController.getGrantedPermissions()
        return when {
            granted.containsAll(readSteps) -> "granted"
            prefs.getBoolean(KEY_ASKED, false) -> "denied"
            else -> "not_determined"
        }
    }

    @PluginMethod
    fun requestAuthorization(call: PluginCall) {
        if (availability() != "available") return call.reject("Health Connect unavailable", "UNAVAILABLE")
        prefs.edit().putBoolean(KEY_ASKED, true).apply()
        val intent = permissionContract.createIntent(context, readSteps)
        startActivityForResult(call, intent, "onPermissionResult")
    }

    @ActivityCallback
    private fun onPermissionResult(call: PluginCall?, result: ActivityResult) {
        if (call == null) return
        // The contract's own parse, so a changed result shape is its problem.
        permissionContract.parseResult(result.resultCode, result.data)
        scope.launch {
            try {
                call.resolve(JSObject().put("authorization", authorization()))
            } catch (e: Exception) {
                call.reject(e.message ?: "authorization check failed", "QUERY_FAILED")
            }
        }
    }

    @PluginMethod
    fun revokeAuthorization(call: PluginCall) {
        if (availability() != "available") return call.resolve(JSObject().put("revoked", false))
        scope.launch {
            try {
                client().permissionController.revokeAllPermissions()
                call.resolve(JSObject().put("revoked", true))
            } catch (e: Exception) {
                call.resolve(JSObject().put("revoked", false))
            }
        }
    }

    // ── steps ────────────────────────────────────────────────────────────

    /**
     * One entry per local calendar day, start through end inclusive.
     *
     * `aggregateGroupByPeriod` over `StepsRecord.COUNT_TOTAL` is Health
     * Connect's own total: it removes steps two apps wrote for the same walk,
     * by the user's data-source priority. Adding StepsRecords up would not.
     *
     * Slicing by `Period.ofDays(1)` over a LocalDateTime range cuts calendar
     * days in each record's own zone offset, so DST days stay single days and
     * a walk counts on the local day it happened, even after travel. The
     * `timeZone` argument is therefore not needed here (HealthKit uses it).
     *
     * Without READ_HEALTH_DATA_HISTORY (not requested), Health Connect returns
     * nothing older than 30 days before the first grant — those days come back
     * as null, i.e. "nothing recorded".
     */
    @PluginMethod
    fun readDailySteps(call: PluginCall) {
        val start = parseDay(call.getString("start"))
        val end = parseDay(call.getString("end"))
        if (start == null || end == null || end.isBefore(start)) {
            return call.reject("start and end must be YYYY-MM-DD, start <= end", "BAD_ARGUMENTS")
        }
        if (availability() != "available") return call.reject("Health Connect unavailable", "QUERY_FAILED")

        scope.launch {
            try {
                val groups = client().aggregateGroupByPeriod(
                    AggregateGroupByPeriodRequest(
                        metrics = setOf(StepsRecord.COUNT_TOTAL),
                        timeRangeFilter = TimeRangeFilter.between(
                            start.atStartOfDay(), end.plusDays(1).atStartOfDay()),
                        timeRangeSlicer = Period.ofDays(1),
                    )
                )
                // Days with no data may be absent from the result; every day
                // in the range is still reported, as null.
                val byDay: Map<LocalDate, Long?> =
                    groups.associate { it.startTime.toLocalDate() to it.result[StepsRecord.COUNT_TOTAL] }
                val days = JSArray()
                var day = start
                while (!day.isAfter(end)) {
                    val steps = byDay[day]
                    days.put(JSObject().put("date", day.toString()).put("steps", steps ?: JSObject.NULL))
                    day = day.plusDays(1)
                }
                call.resolve(JSObject().put("days", days))
            } catch (e: SecurityException) {
                // Permission withdrawn between the check and the read.
                call.reject("step permission not granted", "QUERY_FAILED")
            } catch (e: Exception) {
                // Message only — never a record — and not logged.
                call.reject(e.message ?: "step query failed", "QUERY_FAILED")
            }
        }
    }

    // ── navigation ───────────────────────────────────────────────────────

    /** FitLink's page in Health Connect, where the user turns Steps back on. */
    @PluginMethod
    fun openHealthSettings(call: PluginCall) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Intent("android.health.connect.action.MANAGE_HEALTH_PERMISSIONS")
                .putExtra(Intent.EXTRA_PACKAGE_NAME, context.packageName)
        } else {
            Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)
        }
        call.resolve(JSObject().put("opened", launch(intent)))
    }

    /** Health Connect's Play Store page (Android 9–13, or an outdated install). */
    @PluginMethod
    fun openStoreListing(call: PluginCall) {
        val uri = Uri.parse("market://details?id=$PROVIDER_PACKAGE&url=healthconnect%3A%2F%2Fonboarding")
        val intent = Intent(Intent.ACTION_VIEW, uri)
            .setPackage("com.android.vending")
            .putExtra("overlay", true)
            .putExtra("callerId", context.packageName)
        call.resolve(JSObject().put("opened", launch(intent)))
    }

    // ── helpers ──────────────────────────────────────────────────────────

    private fun client(): HealthConnectClient = HealthConnectClient.getOrCreate(context)

    private fun launch(intent: Intent): Boolean = try {
        activity.startActivity(intent)
        true
    } catch (e: Exception) {
        false
    }

    private fun parseDay(value: String?): LocalDate? = try {
        value?.let(LocalDate::parse)
    } catch (e: DateTimeParseException) {
        null
    }

    private companion object {
        const val PROVIDER_PACKAGE = "com.google.android.apps.healthdata"
        const val KEY_ASKED = "steps_permission_asked"
    }
}
