package io.github.aotlover9baseeth.synergy.tile

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.aotlover9baseeth.synergy.SynergyApplication
import io.github.aotlover9baseeth.synergy.bluetooth.ManagedDevice
import io.github.aotlover9baseeth.synergy.protocol.Capability
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import io.github.aotlover9baseeth.synergy.system.DeviceSummaryFormatter
import io.github.aotlover9baseeth.synergy.system.NoiseModeCycleHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Quick Settings tile cycling noise control modes on the active connected audio device (§7.8 #1).
 *
 * Displays the active device name and current noise mode subtitle, enters `STATE_UNAVAILABLE` when
 * no noise-control-capable device is connected, and opens Synergy on long-press via
 * `QS_TILE_PREFERENCES`.
 */
class SynergyQuickSettingsTileService : TileService() {

    private var tileScope: CoroutineScope? = null
    private var collectorJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        val scope = tileScope ?: CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            .also { tileScope = it }
        val repo = SynergyApplication.containerFrom(this).repository
        renderTile(repo.activeDevice.value)

        collectorJob?.cancel()
        collectorJob = scope.launch {
            repo.activeDevice.collect { device ->
                renderTile(device)
            }
        }
    }

    override fun onStopListening() {
        collectorJob?.cancel()
        collectorJob = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val container = SynergyApplication.containerFrom(this)
        val device = container.repository.activeDevice.value ?: return
        val nextMode = NoiseModeCycleHelper.nextMode(device) ?: return

        val scope = tileScope ?: CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            .also { tileScope = it }
        scope.launch {
            container.repository.setNoiseMode(device.id, nextMode)
            renderTile(container.repository.activeDevice.value)
        }
    }

    override fun onDestroy() {
        collectorJob?.cancel()
        collectorJob = null
        tileScope?.cancel()
        tileScope = null
        super.onDestroy()
    }

    private fun renderTile(device: ManagedDevice?) {
        val tile = qsTile ?: return
        val label = device?.name?.takeIf { it.isNotBlank() } ?: "Synergy ANC"
        tile.label = label

        when {
            device == null || !device.isConnected -> {
                tile.state = Tile.STATE_UNAVAILABLE
                tile.subtitle = "No device"
                tile.contentDescription = "Synergy noise control unavailable, no device connected"
            }

            Capability.NOISE_CONTROL !in device.capabilities -> {
                tile.state = Tile.STATE_UNAVAILABLE
                tile.subtitle = "Unsupported"
                tile.contentDescription = "$label does not support noise control"
            }

            else -> {
                val mode = device.noiseMode
                val subtitle = DeviceSummaryFormatter.formatNoiseMode(mode)
                tile.state = if (mode == NoiseMode.OFF || mode == null) {
                    Tile.STATE_INACTIVE
                } else {
                    Tile.STATE_ACTIVE
                }
                tile.subtitle = subtitle
                tile.contentDescription = "$label noise control: $subtitle"
            }
        }
        tile.updateTile()
    }
}
