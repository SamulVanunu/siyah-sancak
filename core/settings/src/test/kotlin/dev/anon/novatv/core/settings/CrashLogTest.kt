package dev.anon.novatv.core.settings

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CrashLogTest {

    private val log = CrashLog(ApplicationProvider.getApplicationContext())

    @Test
    fun writesReadsAndClearsTheLastCrash() {
        log.clear()
        assertNull(log.read())

        log.write(Thread.currentThread(), IllegalStateException("kanal listesi boş"))

        val text = log.read()!!
        assertTrue(text, text.contains("IllegalStateException: kanal listesi boş"))
        assertTrue(text, text.startsWith("Zaman: "))
        assertTrue(text, text.contains("Cihaz: "))

        log.clear()
        assertNull(log.read())
    }

    @Test
    fun longTracesAreCapped() {
        var error: Throwable = RuntimeException("kök")
        repeat(300) { error = RuntimeException("sarmal $it", error) }

        log.write(Thread.currentThread(), error)

        assertTrue(log.read()!!.length <= CrashLog.MAX_CHARS)
        log.clear()
    }

    @Test
    fun installIsIdempotentAndChainsPreviousHandler() {
        val original = Thread.getDefaultUncaughtExceptionHandler()
        try {
            var forwarded = false
            Thread.setDefaultUncaughtExceptionHandler { _, _ -> forwarded = true }
            log.install()
            val installed = Thread.getDefaultUncaughtExceptionHandler()
            log.install()
            assertTrue(installed === Thread.getDefaultUncaughtExceptionHandler())

            installed!!.uncaughtException(Thread.currentThread(), RuntimeException("çöktü"))

            assertTrue(forwarded)
            assertTrue(log.read()!!.contains("çöktü"))
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(original)
            log.clear()
        }
    }
}
