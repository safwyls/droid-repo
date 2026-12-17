package io.droidremote.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import io.droidremote.protocol.DISNEY_MANUFACTURER_ID
import io.droidremote.protocol.DroidAdvert

data class FoundDroid(val device: BluetoothDevice, val advert: DroidAdvert?, val rssi: Int) {
    val address: String get() = device.address
}

/** Scanning for droids and advertising park beacons from the phone. */
@SuppressLint("MissingPermission")
class DroidRadio(context: Context, private val log: (String) -> Unit) : Radio {
    private val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    override val bluetoothOn: Boolean get() = adapter?.isEnabled == true

    private var scanCallback: ScanCallback? = null
    private var advertiseCallback: AdvertiseCallback? = null

    override fun startScan(onFound: (FoundDroid) -> Unit): Boolean {
        val scanner = adapter?.bluetoothLeScanner ?: run { log("Bluetooth is off"); return false }
        stopScan()
        // Filter on Disney's company id; droids advertise the name "DROID" with 0x0183 data.
        val filter = ScanFilter.Builder().setManufacturerData(DISNEY_MANUFACTURER_ID, ByteArray(0)).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val record = result.scanRecord ?: return
                val data = record.getManufacturerSpecificData(DISNEY_MANUFACTURER_ID)
                val name = record.deviceName ?: result.device.name
                // Droids advertise type 0x03 data and the name DROID; park beacons are type 0x0A.
                val isDroidType = data != null && data.isNotEmpty() && data[0].toInt() == 0x03
                if (name != "DROID" && !isDroidType) return
                onFound(FoundDroid(result.device, DroidAdvert.parse(data), result.rssi))
            }

            override fun onScanFailed(errorCode: Int) {
                log("Scan failed ($errorCode)")
            }
        }
        scanCallback = cb
        scanner.startScan(listOf(filter), settings, cb)
        log("Scanning for droids...")
        return true
    }

    override fun stopScan() {
        val cb = scanCallback ?: return
        adapter?.bluetoothLeScanner?.stopScan(cb)
        scanCallback = null
    }

    /** Droids use random static addresses (Droid-Toolbox connects with BLE_ADDR_RANDOM). */
    override fun device(address: String): BluetoothDevice? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            adapter?.getRemoteLeDevice(address, BluetoothDevice.ADDRESS_TYPE_RANDOM)
        } else {
            adapter?.getRemoteDevice(address)
        }
    }.getOrNull()

    override fun startBeacon(payload: ByteArray, flags: Boolean, onResult: (Boolean) -> Unit) {
        val advertiser = adapter?.bluetoothLeAdvertiser ?: run {
            log("This phone can't advertise BLE beacons"); onResult(false); return
        }
        stopBeacon()
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
            // Android only puts the flags field in a broadcast it calls connectable. The park's beacons and
            // Droid Toolbox's carry it, and nobody has shown whether a droid minds its absence, so it's a choice.
            // Nothing here answers a connection; one that's tried just times out.
            .setConnectable(flags)
            .build()
        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .addManufacturerData(DISNEY_MANUFACTURER_ID, payload)
            .build()
        val cb = object : AdvertiseCallback() {
            override fun onStartSuccess(settingsInEffect: AdvertiseSettings) = onResult(true)
            override fun onStartFailure(errorCode: Int) {
                log("Beacon failed to start ($errorCode)"); onResult(false)
            }
        }
        advertiseCallback = cb
        advertiser.startAdvertising(settings, data, cb)
    }

    override fun stopBeacon() {
        val cb = advertiseCallback ?: return
        adapter?.bluetoothLeAdvertiser?.stopAdvertising(cb)
        advertiseCallback = null
    }
}
