package io.github.aotlover9baseeth.synergy.widget

import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

/**
 * Broadcast receiver hosting [SynergyGlanceWidget] on the Android home screen.
 */
class SynergyWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SynergyGlanceWidget()
}
