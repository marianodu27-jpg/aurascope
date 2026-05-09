package com.aurascope.shizuku

import android.content.pm.PackageManager
import android.util.Log
import rikka.shizuku.Shizuku

object ShizukuPermissionHelper {

    private const val TAG = "ShizukuHelper"
    private const val REQUEST_CODE = 1001

    // ── State ─────────────────────────────────────────────────────────────────

    fun isInstalled(): Boolean = try {
        Shizuku.getBinder() != null || Shizuku.pingBinder()
    } catch (_: Exception) {
        false
    }

    fun isRunning(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Exception) {
        false
    }

    fun hasPermission(): Boolean = try {
        when {
            !isRunning() -> false
            Shizuku.isPreV11() -> true
            else -> Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }
    } catch (_: Exception) {
        false
    }

    fun requestPermission() {
        try {
            if (!Shizuku.isPreV11()) {
                Shizuku.requestPermission(REQUEST_CODE)
            }
        } catch (e: Exception) {
            Log.e(TAG, "requestPermission failed", e)
        }
    }

    // ── Grant / Revoke via pm shell ───────────────────────────────────────────

    /**
     * Grants a runtime permission to [packageName] using Shizuku's privileged shell.
     * Equivalent to: adb shell pm grant <pkg> <perm>
     */
    fun grantRuntimePermission(packageName: String, permission: String): Boolean {
        if (!hasPermission()) {
            Log.w(TAG, "Shizuku not ready – cannot grant $permission")
            return false
        }
        return runPmCommand("grant", packageName, permission)
    }

    /**
     * Revokes a runtime permission from [packageName].
     * Equivalent to: adb shell pm revoke <pkg> <perm>
     */
    fun revokeRuntimePermission(packageName: String, permission: String): Boolean {
        if (!hasPermission()) {
            Log.w(TAG, "Shizuku not ready – cannot revoke $permission")
            return false
        }
        return runPmCommand("revoke", packageName, permission)
    }

    /**
     * Returns all packages that currently hold [permission].
     */
    fun listPackagesWithPermission(permission: String): List<String> {
        if (!hasPermission()) return emptyList()
        return try {
            val process = Shizuku.newProcess(
                arrayOf("sh", "-c", "pm list packages --show-versioncode | grep -v 'package:'"),
                null, null
            )
            // Simpler: use pm list permissions approach
            val listProcess = Shizuku.newProcess(
                arrayOf("sh", "-c",
                    "for pkg in \$(cmd package list packages -3 | cut -d: -f2); do " +
                    "pm get-privapp-permissions \$pkg 2>/dev/null | grep -q '$permission' && echo \$pkg; done"),
                null, null
            )
            listProcess.inputStream.bufferedReader().readLines()
                .filter { it.isNotBlank() }
                .also { listProcess.destroy() }
        } catch (e: Exception) {
            Log.e(TAG, "listPackagesWithPermission failed", e)
            emptyList()
        }
    }

    /**
     * Checks if [packageName] currently holds [permission] (via dumpsys).
     */
    fun checkPackagePermission(packageName: String, permission: String): Boolean {
        if (!hasPermission()) return false
        return try {
            val process = Shizuku.newProcess(
                arrayOf("sh", "-c",
                    "dumpsys package $packageName | grep -A1 '$permission' | grep -q 'granted=true'"),
                null, null
            )
            val exit = process.waitFor()
            process.destroy()
            exit == 0
        } catch (e: Exception) {
            Log.e(TAG, "checkPackagePermission failed", e)
            false
        }
    }

    // ── Internal ──────────────────────────────────────────────────────────────

    private fun runPmCommand(action: String, packageName: String, permission: String): Boolean {
        return try {
            val process = Shizuku.newProcess(
                arrayOf("pm", action, packageName, permission),
                null, null
            )
            val exitCode = process.waitFor()
            val stderr = process.errorStream.bufferedReader().readText()
            process.destroy()

            if (exitCode != 0) {
                Log.e(TAG, "pm $action failed ($exitCode): $stderr")
            } else {
                Log.i(TAG, "pm $action $packageName $permission OK")
            }
            exitCode == 0
        } catch (e: Exception) {
            Log.e(TAG, "runPmCommand exception", e)
            false
        }
    }
}
