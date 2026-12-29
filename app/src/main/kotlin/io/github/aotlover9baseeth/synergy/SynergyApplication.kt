package io.github.aotlover9baseeth.synergy

import android.app.Application
import android.content.Context
import io.github.aotlover9baseeth.synergy.di.SynergyContainer

/**
 * Application entry point owning the single process-wide [SynergyContainer] so the Activity,
 * foreground connection service, companion presence service, Quick Settings tile, Glance widget,
 * and Connect Pop-up share one source of truth (§11).
 */
class SynergyApplication : Application() {

    val container: SynergyContainer by lazy {
        SynergyContainer(this)
    }

    override fun onCreate() {
        super.onCreate()
        container.startBackgroundServices()
    }

    companion object {
        /**
         * Returns the process-wide [SynergyContainer] from any Android [Context].
         */
        fun containerFrom(context: Context): SynergyContainer {
            val app = context.applicationContext as? SynergyApplication
            return app?.container ?: SynergyContainer(context.applicationContext)
        }
    }
}
