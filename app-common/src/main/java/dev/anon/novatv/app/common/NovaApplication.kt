package dev.anon.novatv.app.common

import android.app.Application
import androidx.work.Configuration
import dev.anon.novatv.core.network.DnsMode
import dev.anon.novatv.core.network.NovaDns
import dev.anon.novatv.core.settings.CrashLog
import dev.anon.novatv.core.sync.SyncWorkerFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * İki uygulamanın paylaştığı Application: grafik, çökme kaydı, ağ ayarı ve
 * WorkManager yapılandırması tek yerde. `open`: TV uygulaması doğrudan bu
 * sınıfı, telefon uygulaması kendi `MobileApplication` alt sınıfını kullanır.
 */
open class NovaApplication : Application(), Configuration.Provider {

    val graph: NovaGraph by lazy { NovaGraph(this) }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        // İlk iş: sonraki her çökme dosyaya yazılsın.
        CrashLog(this).install()
        // Güvenli DNS ayarı değiştikçe bir sonraki bağlantıdan geçerli olur.
        appScope.launch {
            runCatching {
                graph.preferences.dnsMode.collect { name -> NovaDns.mode = DnsMode.from(name) }
            }
        }
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(SyncWorkerFactory(graph.syncEngine))
            .build()
}
