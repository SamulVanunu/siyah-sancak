package dev.anon.novatv.core.recording

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/**
 * Kayıt planlayıcısının sözleşmesi: kullanıcı bir programı "kaydet" diye
 * işaretlediğinde plan saklanır, alarm kurulur ve çakışma reddedilir. Alarm
 * kurulumu cihaz uykudayken de çalışmalı; kesin alarm izni yoksa plan yine
 * kurulmalı (yaklaşık alarm), hiçbir yolda çökme olmamalı.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecordingSchedulerTest {

    private class Service
    private class Receiver : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = Unit
    }

    private val context: Context = ApplicationProvider.getApplicationContext()

    /**
     * Boş alan hesabı `StatFs` okur; test ortamında disk raporu güvenilmez.
     * Yer var sayılır, "yer yok" yolu ayrı testte taklit edilir.
     */
    private inner open class FakeStorage : RecordingStorage(context) {
        override fun freeBytes(): Long = 20L * 1024 * 1024 * 1024
    }

    private inner class NoRoomStorage : RecordingStorage(context) {
        override fun freeBytes(): Long = 0L
    }

    private lateinit var store: RecordingStore
    private lateinit var storage: RecordingStorage
    private lateinit var scheduler: RecordingScheduler
    private lateinit var alarms: org.robolectric.shadows.ShadowAlarmManager

    /** Saat kaydırması: testler gerçek saati kullanmaz. */
    private var now = 1_790_000_000_000L

    @Before
    fun setUp() {
        // Üretimde izin verilmişse kesin alarm kurulur; bu varsayılanı açıkça kur.
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        storage = FakeStorage()
        store = RecordingStore(context)
        context.getSharedPreferences("novatv_recordings", Context.MODE_PRIVATE).edit().clear().commit()
        scheduler = RecordingScheduler(
            context = context,
            store = store,
            serviceClass = Service::class.java,
            receiverClass = Receiver::class.java,
            storage = storage,
            clock = { now },
        )
        alarms = shadowOf(context.getSystemService(Context.ALARM_SERVICE) as AlarmManager)
    }

    @After
    fun tearDown() {
        context.getSharedPreferences("novatv_recordings", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun plan(
        id: String = "rec-1",
        channel: String = "TRT 1",
        startOffsetMs: Long = HOUR,
        durationMs: Long = 30 * MINUTE,
    ) = RecordingPlan(
        id = id,
        channelId = 7,
        channelName = channel,
        title = "Akşam Kuşağı",
        startAt = now + startOffsetMs,
        endAt = now + startOffsetMs + durationMs,
    )

    @Test
    fun planSaklanirVeAlarmKurilir() {
        val result = scheduler.schedule(plan())

        assertTrue(result is ScheduleResult.Scheduled)
        val scheduled = result as ScheduleResult.Scheduled
        assertEquals(now + HOUR, scheduled.startsAt)
        assertNotNull(store.plan("rec-1"))
        assertEquals(RecordingStatus.SCHEDULED.name, store.entry("rec-1")?.status)

        val alarm = alarms.nextScheduledAlarm
        assertNotNull("alarm kurulmadı", alarm)
        assertEquals(now + HOUR, alarm!!.triggerAtTime)
        // Alarm, alıcıya hangi kaydın başlayacağını söyleyen yayını taşır.
        val intent = shadowOf(alarm.operation).savedIntent
        assertEquals(RecordingScheduler.ACTION_RECORD, intent.action)
        assertEquals("rec-1", intent.getStringExtra(RecordingScheduler.EXTRA_ID))
        assertEquals(ShadowAlarmManager.WINDOW_EXACT, alarm.windowLengthMs)
    }

    @Test
    fun bitmisProgramReddedilir() {
        val result = scheduler.schedule(plan(startOffsetMs = -3 * HOUR, durationMs = HOUR))

        assertTrue(result is ScheduleResult.Rejected)
        assertEquals("Program sona ermiş", (result as ScheduleResult.Rejected).reason)
        assertNull(store.plan("rec-1"))
    }

    @Test
    fun yerYoksaPlanReddedilir() {
        scheduler = RecordingScheduler(
            context = context,
            store = store,
            serviceClass = Service::class.java,
            receiverClass = Receiver::class.java,
            storage = NoRoomStorage(),
            clock = { now },
        )

        val result = scheduler.schedule(plan())

        assertEquals(
            "Kayıt için yeterli boş alan yok",
            (result as ScheduleResult.Rejected).reason,
        )
        assertNull(store.plan("rec-1"))
    }

    @Test
    fun cakisanPlanReddedilirVeNedeniniSoyleir() {
        scheduler.schedule(plan(id = "rec-a", channel = "Belgesel TV"))

        val result = scheduler.schedule(plan(id = "rec-b", channel = "Katip TV"))

        assertTrue(result is ScheduleResult.Rejected)
        val reason = (result as ScheduleResult.Rejected).reason
        assertTrue("çakışma kanalı söylenmeli: $reason", reason.contains("Belgesel TV"))
        assertNull(store.plan("rec-b"))
    }

    @Test
    fun ardIsikPlanlarKabulEdilir() {
        assertTrue(scheduler.schedule(plan(id = "rec-a")) is ScheduleResult.Scheduled)
        // İkinci plan birincinin bitişinde başlıyor: kesişim yok.
        assertTrue(
            scheduler.schedule(
                plan(id = "rec-b", startOffsetMs = HOUR + 31 * MINUTE),
            ) is ScheduleResult.Scheduled,
        )
        assertEquals(2, store.plans().size)
    }

    @Test
    fun iptalPlaniVeAlarmiKaldirir() {
        scheduler.schedule(plan())

        scheduler.cancel("rec-1")

        assertNull(store.plan("rec-1"))
        assertEquals(RecordingStatus.CANCELLED.name, store.entry("rec-1")?.status)
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }

    /**
     * Açılış senaryosu: cihaz kapalıyken geçen planlar "kaçırıldı" olarak
     * kapatılır, gelecekteki planlar yeniden alarmlandırılır. Alarm kurulmazsa
     * kullanıcı kaydı hiç beklememiş olur.
     */
    @Test
    fun acilistaGecmisPlanlarKapatilirGelecekYenidenKurularak() {
        // Mağazada duran planlar: cihaz kapalıyken alarm kaybolmuştur.
        store.addPlan(plan(id = "rec-old", startOffsetMs = -2 * HOUR, durationMs = HOUR))
        store.addPlan(plan(id = "rec-future", startOffsetMs = 5 * HOUR))

        scheduler.reschedule()

        assertEquals(RecordingStatus.FAILED.name, store.entry("rec-old")?.status)
        assertEquals("Kayıt zamanı kaçırıldı", store.entry("rec-old")?.message)
        assertNotNull(store.plan("rec-future"))
        assertEquals(1, alarms.scheduledAlarms.size)
        assertEquals(now + 5 * HOUR, alarms.nextScheduledAlarm?.triggerAtTime)
    }

    /**
     * Kesin alarm izni olmayan sürümde (API 31+) plan yine kurulur: yaklaşık
     * alarma düşülür, kullanıcı reddedilmez.
     */
    @Test
    @Config(sdk = [33])
    fun kesinAlarmIzniYoksaYaklasikAlarmaDuser() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        try {
            assertTrue(scheduler.schedule(plan()) is ScheduleResult.Scheduled)

            val alarm = alarms.nextScheduledAlarm
            assertNotNull(store.plan("rec-1"))
            assertNotNull(alarm)
            assertEquals(ShadowAlarmManager.WINDOW_HEURISTIC, alarm!!.windowLengthMs)
        } finally {
            ShadowAlarmManager.setCanScheduleExactAlarms(true)
        }
    }

    private companion object {
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
    }
}
