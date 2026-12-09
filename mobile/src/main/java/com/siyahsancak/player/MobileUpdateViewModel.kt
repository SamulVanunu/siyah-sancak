package com.siyahsancak.player

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.anon.novatv.app.common.NovaGraph
import dev.anon.novatv.core.update.UpdateChecker
import dev.anon.novatv.core.update.UpdateDownloader
import dev.anon.novatv.core.update.UpdateCheckResult
import dev.anon.novatv.core.update.UpdateInfo
import dev.anon.novatv.core.update.resolveUpdateCheck
import dev.anon.novatv.core.update.shouldCheckForUpdate
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/** Mobil uygulamanın güncelleme akışı; "Daha → Güncelleme" bunu çizer. */
sealed interface MobileUpdateState {
    data object Idle : MobileUpdateState

    /** Düğmeye basıldı ve daha yeni sürüm yok. */
    data object UpToDate : MobileUpdateState
    data class Available(val info: UpdateInfo) : MobileUpdateState
    data object Checking : MobileUpdateState
    data class Downloading(val fraction: Float) : MobileUpdateState
    data object Installing : MobileUpdateState
    data class Failed(val message: String) : MobileUpdateState
}

/**
 * GitHub sürümlerini denetler, APK'yı indirir, doğrular ve sistem kurulum
 * ekranına verir.
 *
 * Kurulum sessiz değildir: dosya FileProvider ile paylaşılır, onayı
 * kullanıcı sistem ekranında verir. `REQUEST_INSTALL_PACKAGES` izni yoksa
 * önce ilgili ayar ekranı açılır; dönüşte [resumeInstall] indirilmiş dosyayı
 * yeniden indirmeden kurulumu sürdürür.
 */
class MobileUpdateViewModel(
    app: Application,
    private val graph: NovaGraph,
) : AndroidViewModel(app) {

    private val context = app
    private val http = OkHttpClient()
    private val checker = UpdateChecker(http)
    private val downloader = UpdateDownloader(http)

    private val _state = MutableStateFlow<MobileUpdateState>(MobileUpdateState.Idle)
    val state: StateFlow<MobileUpdateState> = _state.asStateFlow()

    @Suppress("DEPRECATION")
    val versionName: String = app.packageManager
        .getPackageInfo(app.packageName, 0)
        .versionName
        ?: "0.0.0"

    /** İzin ekranından dönünce kurulacak, doğrulanmış dosya. */
    private var pendingApk: File? = null

    /** İndirilmiş/indirilecek sürüm; izin akışı boyunca hatırlanır. */
    private var pendingInfo: UpdateInfo? = null

    /** İzin ekranı bir kez açılır; dönüşte kullanıcıyı döngüye sokmayız. */
    private var permissionAsked = false

    /**
     * Sürümü denetler. [force] değilse son başarılı denetim 24 saatten yeni
     * olduğu sürece ağa çıkılmaz; başarısız denetim sayacı işaretlemez, yoksa
     * tek bir çevrimdışı açılış bir sonraki denetimi bir gün geciktirir.
     *
     * Kendiliğinden denetim sessizdir (açılışta hata göstermeyiz); düğmeye
     * basan kullanıcı ise sonuç bekler: "başka sürüm yok" ya da hata yazılır.
     */
    fun check(force: Boolean = false) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            if (!shouldCheckForUpdate(graph.preferences.updateLastCheck.first(), now, force)) {
                return@launch
            }
            _state.value = MobileUpdateState.Checking
            val result = runCatching { checker.latest() }
            // Damga yalnız başarılı denetimde işlenir (bkz. shouldCheckForUpdate).
            if (result.isSuccess) graph.preferences.setUpdateLastCheck(now)
            _state.value = when (
                val decision = resolveUpdateCheck(result.getOrNull(), versionName, force)
            ) {
                is UpdateCheckResult.Available -> MobileUpdateState.Available(decision.info)
                UpdateCheckResult.UpToDate -> MobileUpdateState.UpToDate
                UpdateCheckResult.Silent -> MobileUpdateState.Idle
                UpdateCheckResult.Failed -> MobileUpdateState.Failed("Sürüm denetlenemedi")
            }
        }
    }

    /** Kullanıcının "İndir ve kur" düğmesi. */
    fun install() {
        val info = when (val current = _state.value) {
            is MobileUpdateState.Available -> current.info
            is MobileUpdateState.Failed -> pendingInfo
            else -> pendingInfo
        } ?: return
        pendingInfo = info
        viewModelScope.launch {
            val target = pendingApk?.takeIf { it.exists() } ?: download(info) ?: return@launch
            if (!canInstall()) {
                pendingApk = target
                if (!permissionAsked) {
                    permissionAsked = true
                    _state.value = MobileUpdateState.Failed("Kurulum izni gerekli")
                    openInstallPermission()
                }
                return@launch
            }
            launchInstaller(target)
        }
    }

    /**
     * İzin ekranından dönüşte çağrılır: doğrulanmış dosya hazırsa ve izin
     * verildiyse kurulum ekranını açar. Dosya yoksa hiçbir şey yapmaz.
     */
    fun resumeInstall() {
        val target = pendingApk?.takeIf { it.exists() } ?: return
        if (!canInstall()) return
        launchInstaller(target)
    }

    private suspend fun download(info: UpdateInfo): File? {
        _state.value = MobileUpdateState.Downloading(0f)
        return withContext(Dispatchers.IO) {
            runCatching {
                val sums = downloader.sums(info)
                // FileProvider yalnız cacheDir/updates ağacını paylaşır.
                val target = File(File(context.cacheDir, "updates"), info.apkName)
                downloader.fetch(info, target, sums) { fraction ->
                    _state.value = MobileUpdateState.Downloading(fraction)
                }
                target
            }.getOrElse { error ->
                _state.value = MobileUpdateState.Failed(
                    error.message ?: "Güncelleme indirilemedi",
                )
                null
            }
        }
    }

    private fun launchInstaller(target: File) {
        _state.value = MobileUpdateState.Installing
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", target)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent) }.isFailure) {
            _state.value = MobileUpdateState.Failed("Kurulum ekranı açılamadı")
            return
        }
        pendingApk = null
        pendingInfo = null
        permissionAsked = false
        _state.value = MobileUpdateState.Idle
    }

    private fun canInstall(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        return context.packageManager.canRequestPackageInstalls()
    }

    private fun openInstallPermission() {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
            .setData(Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    companion object {
        fun factory(app: Application, graph: NovaGraph) = viewModelFactory {
            initializer { MobileUpdateViewModel(app, graph) }
        }
    }
}
