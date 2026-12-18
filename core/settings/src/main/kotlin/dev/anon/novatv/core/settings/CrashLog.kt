package dev.anon.novatv.core.settings

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Son çökmenin kaydı.
 *
 * Uygulama yakalanmamış bir hatayla kapanırken neden bir dosyaya yazılır;
 * Ayarlar'da okunup kopyalanabilir. Yalnız son çökme tutulur, en fazla
 * [MAX_CHARS] karakter. Kayıt cihazdan çıkmaz: gönderme yok, ağ yok.
 */
class CrashLog(context: Context) {

    private val appContext = context.applicationContext
    private val file = File(appContext.filesDir, FILE_NAME)

    /** Varsayılan işleyiciyi sarar; çökme yine sistemin işleyicisine iletilir. */
    fun install() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous is Handler) return
        Thread.setDefaultUncaughtExceptionHandler(Handler(previous))
    }

    fun read(): String? = runCatching { file.takeIf { it.exists() }?.readText() }
        .getOrNull()
        ?.takeIf { it.isNotBlank() }

    fun clear() {
        runCatching { file.delete() }
    }

    internal fun write(thread: Thread, error: Throwable) {
        runCatching { file.writeText(format(thread, error)) }
    }

    internal fun format(thread: Thread, error: Throwable): String {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        val version = runCatching {
            appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName
        }.getOrNull() ?: "?"
        val header = buildString {
            appendLine("Zaman: " + SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date()))
            appendLine("Sürüm: $version")
            appendLine("Cihaz: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})")
            appendLine("İş parçacığı: ${thread.name}")
            appendLine()
        }
        return (header + trace).take(MAX_CHARS)
    }

    private inner class Handler(
        private val previous: Thread.UncaughtExceptionHandler?,
    ) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(thread: Thread, error: Throwable) {
            write(thread, error)
            previous?.uncaughtException(thread, error)
        }
    }

    companion object {
        const val FILE_NAME = "son-cokme.txt"
        const val MAX_CHARS = 16_000
    }
}
