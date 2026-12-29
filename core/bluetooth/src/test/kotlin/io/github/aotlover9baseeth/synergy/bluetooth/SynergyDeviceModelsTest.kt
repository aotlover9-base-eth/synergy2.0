package io.github.aotlover9baseeth.synergy.bluetooth

import io.github.aotlover9baseeth.synergy.protocol.Capability
import io.github.aotlover9baseeth.synergy.protocol.CommandResult
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import io.github.aotlover9baseeth.synergy.protocol.SupportStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SynergyDeviceModelsTest {

    @Test
    fun bluetoothTransportType_exposesExpectedEntries() {
        assertEquals(
            listOf(
                BluetoothTransportType.CLASSIC,
                BluetoothTransportType.BLE,
                BluetoothTransportType.DUAL,
                BluetoothTransportType.UNKNOWN,
            ),
            BluetoothTransportType.entries,
        )
    }

    @Test
    fun connectionProfile_defaultsToUnknownAndDisconnected() {
        val profile = ConnectionProfile()

        assertEquals(BluetoothTransportType.UNKNOWN, profile.transportType)
        assertFalse(profile.isA2dpConnected)
        assertFalse(profile.isHfpConnected)
        assertFalse(profile.isBleConnected)
        assertNull(profile.activeCodec)
        assertNull(profile.sampleRateHz)
        assertNull(profile.bitDepth)
    }

    @Test
    fun batteryStatus_defaultsToNoReadingsAndDetectsRealReadings() {
        val empty = BatteryStatus()
        assertFalse(empty.hasAnyReading)
        assertNull(empty.singlePercent)
        assertNull(empty.leftPercent)
        assertNull(empty.rightPercent)
        assertNull(empty.casePercent)

        val earbuds = BatteryStatus(leftPercent = 85, rightPercent = 80, casePercent = 60)
        assertTrue(earbuds.hasAnyReading)
        assertEquals(85, earbuds.leftPercent)
        assertEquals(80, earbuds.rightPercent)
        assertEquals(60, earbuds.casePercent)
    }

    @Test
    fun managedDevice_defaultsUnknownFieldsToNullWithoutFakeData() {
        val device = ManagedDevice(
            id = "dev-1",
            name = null,
            kind = DeviceKind.HEADPHONES,
            supportStatus = SupportStatus.BETA,
        )

        assertEquals("dev-1", device.id)
        assertNull(device.name)
        assertEquals(DeviceKind.HEADPHONES, device.kind)
        assertEquals(SupportStatus.BETA, device.supportStatus)
        assertNull(device.driverId)
        assertFalse(device.isConnected)
        assertNull(device.noiseMode)
        assertNull(device.ancStrength)
        assertNull(device.transparencyStrength)
        assertNull(device.ambientVolume)
        assertNull(device.wearDetected)
        assertNull(device.touchLocked)
        assertNull(device.firmwareVersion)
        assertTrue(device.capabilities.isEmpty())
        assertTrue(device.serviceUuids.isEmpty())
        assertFalse(device.battery.hasAnyReading)
    }

    @Test
    fun discoveredBluetoothDevice_defaultsToUnbondedAndDisconnected() {
        val discovered = DiscoveredBluetoothDevice(
            id = "disc-1",
            name = "Test Buds",
            kind = DeviceKind.EARBUDS,
        )

        assertEquals(BluetoothTransportType.UNKNOWN, discovered.transportType)
        assertFalse(discovered.isBonded)
        assertFalse(discovered.isConnected)
        assertNull(discovered.rssiDbm)
        assertTrue(discovered.serviceUuids.isEmpty())
    }

    @Test
    fun diagnosticLogEntry_defaultsToInfoLevelAndNullDeviceId() {
        val entry = DiagnosticLogEntry(
            timestampEpochMs = 1_700_000_000_000L,
            tag = "Discovery",
            message = "Scan started",
        )

        assertEquals(DiagnosticLevel.INFO, entry.level)
        assertNull(entry.deviceId)
        assertEquals("Discovery", entry.tag)
        assertEquals("Scan started", entry.message)
    }

    @Test
    fun deviceRepository_contractSupportsStateObservationAndCommands() = runTest {
        val initialDevice = ManagedDevice(
            id = "dev-1",
            name = "Reference Cans",
            kind = DeviceKind.HEADPHONES,
            supportStatus = SupportStatus.VERIFIED,
            isConnected = true,
            capabilities = setOf(Capability.NOISE_CONTROL, Capability.BATTERY_SINGLE),
        )
        val repo = FakeDeviceRepository(initialDevice)

        assertEquals(listOf(initialDevice), repo.managedDevices.value)
        assertEquals(initialDevice, repo.activeDevice.value)

        val result = repo.setNoiseMode("dev-1", NoiseMode.NOISE_CANCELLING)
        assertEquals(CommandResult.Success, result)
        assertEquals(NoiseMode.NOISE_CANCELLING, repo.activeDevice.value?.noiseMode)
    }

    private class FakeDeviceRepository(initial: ManagedDevice) : DeviceRepository {
        private val _managedDevices = MutableStateFlow(listOf(initial))
        override val managedDevices: StateFlow<List<ManagedDevice>> = _managedDevices

        private val _activeDevice = MutableStateFlow<ManagedDevice?>(initial)
        override val activeDevice: StateFlow<ManagedDevice?> = _activeDevice

        override val discoveredDevices: StateFlow<List<DiscoveredBluetoothDevice>> =
            MutableStateFlow(emptyList())

        private val _diagnosticLogs = MutableStateFlow<List<DiagnosticLogEntry>>(emptyList())
        override val diagnosticLogs: StateFlow<List<DiagnosticLogEntry>> = _diagnosticLogs

        override suspend fun refreshDevices() = Unit

        override suspend fun selectActiveDevice(deviceId: String): CommandResult {
            val found = _managedDevices.value.firstOrNull { it.id == deviceId }
                ?: return CommandResult.Unsupported("Unknown device")
            _activeDevice.value = found
            return CommandResult.Success
        }

        override suspend fun connect(deviceId: String): CommandResult = CommandResult.Success

        override suspend fun disconnect(deviceId: String): CommandResult = CommandResult.Success

        override suspend fun setNoiseMode(deviceId: String, mode: NoiseMode): CommandResult {
            val current = _activeDevice.value ?: return CommandResult.NotConnected
            if (current.id != deviceId) return CommandResult.NotConnected
            val updated = current.copy(noiseMode = mode)
            _activeDevice.value = updated
            _managedDevices.value = _managedDevices.value.map { if (it.id == deviceId) updated else it }
            return CommandResult.Success
        }

        override suspend fun setAncStrength(deviceId: String, level: Int): CommandResult =
            CommandResult.Unsupported("Not implemented in fake")

        override suspend fun setTransparencyStrength(deviceId: String, level: Int): CommandResult =
            CommandResult.Unsupported("Not implemented in fake")

        override suspend fun setAmbientVolume(deviceId: String, level: Int): CommandResult =
            CommandResult.Unsupported("Not implemented in fake")

        override suspend fun setTouchLock(deviceId: String, locked: Boolean): CommandResult =
            CommandResult.Unsupported("Not implemented in fake")

        override suspend fun triggerFindDevice(deviceId: String): CommandResult =
            CommandResult.Unsupported("Not implemented in fake")

        override suspend fun sendCommand(deviceId: String, command: DeviceCommand): CommandResult =
            when (command) {
                is DeviceCommand.SetNoiseMode -> setNoiseMode(deviceId, command.mode)
                is DeviceCommand.SetAncStrength -> setAncStrength(deviceId, command.level)
                is DeviceCommand.SetTransparencyStrength -> setTransparencyStrength(deviceId, command.level)
                is DeviceCommand.SetAmbientVolume -> setAmbientVolume(deviceId, command.level)
                is DeviceCommand.SetTouchLock -> setTouchLock(deviceId, command.locked)
                is DeviceCommand.SetFindDevice -> if (command.active) triggerFindDevice(deviceId) else CommandResult.Success
                is DeviceCommand.SetWearingDetection -> CommandResult.Unsupported("Not implemented in fake")
                is DeviceCommand.SetDeviceEq -> CommandResult.Unsupported("Not implemented in fake")
            }

        override fun clearDiagnosticLogs() {
            _diagnosticLogs.value = emptyList()
        }
    }
}
