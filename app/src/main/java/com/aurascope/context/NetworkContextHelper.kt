package com.aurascope.context

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log

class NetworkContextHelper(private val context: Context) {

    companion object {
        private const val TAG = "NetworkCtx"
        private const val PREFS = "aurascope_network"
        private const val KEY_HOME_SSID = "home_ssid"
        private const val KEY_HOME_BT_DEVICES = "home_bt_devices"
        private const val KEY_CAR_BT_DEVICES = "car_bt_devices"
    }

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val wifiManager = context.applicationContext
        .getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val bluetoothAdapter: BluetoothAdapter? by lazy {
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    }

    // ── WiFi ──────────────────────────────────────────────────────────────────

    fun currentSsid(): String? {
        return try {
            val info = wifiManager.connectionInfo
            info?.ssid?.replace("\"", "")?.takeIf { it != "<unknown ssid>" && it.isNotBlank() }
        } catch (e: Exception) {
            Log.e(TAG, "currentSsid error", e)
            null
        }
    }

    fun isConnectedToHomeSsid(): Boolean {
        val homeSsid = prefs.getString(KEY_HOME_SSID, null) ?: return false
        return currentSsid() == homeSsid
    }

    fun saveHomeSsid() {
        currentSsid()?.let {
            prefs.edit().putString(KEY_HOME_SSID, it).apply()
            Log.i(TAG, "Saved home SSID: $it")
        }
    }

    fun getHomeSsid(): String? = prefs.getString(KEY_HOME_SSID, null)

    // ── Bluetooth ─────────────────────────────────────────────────────────────

    fun connectedBluetoothDevices(): Set<String> {
        return try {
            bluetoothAdapter?.bondedDevices
                ?.filter { isConnected(it) }
                ?.map { it.address }
                ?.toSet()
                ?: emptySet()
        } catch (e: Exception) {
            Log.e(TAG, "connectedBluetooth error", e)
            emptySet()
        }
    }

    fun isConnectedToCarBluetooth(): Boolean {
        val carDevices = prefs.getStringSet(KEY_CAR_BT_DEVICES, emptySet()) ?: return false
        if (carDevices.isEmpty()) return false
        return connectedBluetoothDevices().any { it in carDevices }
    }

    fun isConnectedToHomeBluetooth(): Boolean {
        val homeDevices = prefs.getStringSet(KEY_HOME_BT_DEVICES, emptySet()) ?: return false
        if (homeDevices.isEmpty()) return false
        return connectedBluetoothDevices().any { it in homeDevices }
    }

    fun saveCurrentDeviceAsCarBluetooth(address: String) {
        val current = prefs.getStringSet(KEY_CAR_BT_DEVICES, mutableSetOf())!!.toMutableSet()
        current.add(address)
        prefs.edit().putStringSet(KEY_CAR_BT_DEVICES, current).apply()
    }

    fun saveCurrentDeviceAsHomeBluetooth(address: String) {
        val current = prefs.getStringSet(KEY_HOME_BT_DEVICES, mutableSetOf())!!.toMutableSet()
        current.add(address)
        prefs.edit().putStringSet(KEY_HOME_BT_DEVICES, current).apply()
    }

    fun getBondedDevices(): List<Pair<String, String>> {
        return try {
            bluetoothAdapter?.bondedDevices
                ?.map { Pair(it.address, it.name ?: it.address) }
                ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun isConnected(device: BluetoothDevice): Boolean {
        return try {
            val method = BluetoothDevice::class.java.getMethod("isConnected")
            method.invoke(device) as Boolean
        } catch (_: Exception) {
            false
        }
    }

    // ── Internet connectivity ─────────────────────────────────────────────────

    fun isOnline(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            cm.activeNetwork != null
        } else {
            @Suppress("DEPRECATION")
            cm.activeNetworkInfo?.isConnected == true
        }
    }
}
