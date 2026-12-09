package dev.anon.novatv.feature.player

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.paging.PagingData
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.anon.novatv.core.model.Channel
import dev.anon.novatv.core.model.EpgProgram
import dev.anon.novatv.core.player.PlaybackController
import dev.anon.novatv.core.settings.PreferenceStore
import dev.anon.novatv.core.sync.ChannelFilter
import dev.anon.novatv.core.sync.EpgNowNext
import dev.anon.novatv.core.sync.ChannelRepository
import dev.anon.novatv.core.sync.GroupItem
import dev.anon.novatv.core.sync.NowNext
import dev.anon.novatv.core.sync.ResolvedStream
import dev.anon.novatv.ui.theme.NovaTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class PlayerOsdTest {

    @get:Rule
    val rule = createComposeRule()

    private lateinit var controller: PlaybackController
    private lateinit var viewModel: PlayerViewModel
    private lateinit var server: ServerSocket
    private val held = CopyOnWriteArrayList<Socket>()
    private var backToChannels = 0
    @Volatile private var pickedChannel: Channel? = null

    /**
     * Oynatıcıya verilen sahte rehber. Testler akışın değerini değiştirerek
     * hem "rehber var" hem "rehber yok" durumunu aynı kurulumla görür.
     */
    private val guide = MutableStateFlow(
        NowNext(
            now = program("Akşam Bülteni", 3_600_000L),
            next = program("Gece Sineması", 7_200_000L),
        ),
    )

    private val epg = EpgNowNext { guide }

    /** OSD'deki kanal listesinde gösterilen sıra ([FakeChannelRepository] ile aynı kanal). */
    private val listed = Channel(
        id = CHANNEL_ID,
        playlistId = 1,
        remoteId = "1",
        name = "TRT 1",
        groupName = "Ulusal",
    )
    private val channelSteps = CopyOnWriteArrayList<Int>()

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext

        // Yayın isteğini yanıtsız bırakan yerel soket: oynatıcı Buffering'de kalır,
        // hata katmanı testin önüne geçmez.
        server = ServerSocket(0)
        Thread {
            runCatching {
                while (!server.isClosed) {
                    held += server.accept()
                }
            }
        }.apply { isDaemon = true }.start()

        onMain { controller = PlaybackController(context) }

        val preferences = PreferenceStore(
            PreferenceDataStoreFactory.create(
                produceFile = { File(context.cacheDir, "player-${System.nanoTime()}.preferences_pb") },
            ),
        )
        viewModel = PlayerViewModel(
            playbackController = controller,
            repository = FakeChannelRepository(),
            resolver = ChannelStreamResolver {
                ResolvedStream("http://127.0.0.1:${server.localPort}/live.m3u8")
            },
            preferenceStore = preferences,
            epg = epg,
        )

        rule.setContent {
            NovaTheme {
                val state by viewModel.state.collectAsState()
                PlayerScreen(
                    state = state,
                    controller = controller,
                    onToggleOsd = viewModel::toggleOsd,
                    onHideOsd = viewModel::hideOsd,
                    onRetry = viewModel::retry,
                    onBackToChannels = { backToChannels += 1 },
                    onChannelStep = { channelSteps += it },
                    channelOrder = MutableStateFlow(listOf(listed)),
                    onSelectChannel = { pickedChannel = it },
                    onSeekBack = viewModel::seekBack,
                    onCycleAspect = viewModel::cycleAspect,
                    onCycleBuffer = viewModel::cycleBuffer,
                    onSelectAudio = viewModel::selectAudio,
                    onSelectSubtitle = viewModel::selectSubtitle,
                    onMenuOpenChange = viewModel::keepOsdVisible,
                )
            }
        }

        onMain { viewModel.open(CHANNEL_ID) }
        rule.waitUntil(timeoutMillis = 5_000) { focused("player-root") }
    }

    @After
    fun tearDown() {
        runCatching { server.close() }
        held.forEach { runCatching { it.close() } }
        onMain { controller.release() }
    }

    @Test
    fun centerKeyOpensOsdAndItHidesAfterFourSeconds() {
        rule.onNodeWithTag("player-root").performKeyInput { pressKey(Key.DirectionCenter) }
        rule.waitUntil(timeoutMillis = 3_000) { exists("osd-channels") }

        rule.waitUntil(timeoutMillis = 8_000) { !exists("osd-channels") }
    }

    @Test
    fun infoKeyOpensOsd() {
        rule.onNodeWithTag("player-root").performKeyInput { pressKey(Key.Info) }

        rule.waitUntil(timeoutMillis = 3_000) { exists("osd-channels") }
        rule.onNodeWithTag("osd-channel-name").assertExists()
    }

    /**
     * Kanal listesi yayının üstünde açılır: kumandayla kanal ararken
     * oynatmayı kapatmamak için "Kanallar" artık listeyi OSD'nin içinde
     * gösterir, geri düğmesi ayrı bir "Çık" düğmesidir.
     */
    @Test
    fun channelListOpensOverPlayback() {
        rule.onNodeWithTag("player-root").performKeyInput { pressKey(Key.Info) }
        rule.waitUntil(timeoutMillis = 3_000) { exists("osd-channel-list") }

        rule.onNodeWithTag("osd-channel-list").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(timeoutMillis = 3_000) { exists("osd-channel-picker") }
        rule.onNodeWithTag("osd-channel-${listed.id}")
            .performSemanticsAction(SemanticsActions.OnClick)

        rule.waitUntil(timeoutMillis = 3_000) { pickedChannel?.id == listed.id }
        assertEquals(0, backToChannels)
    }

    @Test
    fun channelsButtonReturnsToChannelList() {
        rule.onNodeWithTag("player-root").performKeyInput { pressKey(Key.DirectionCenter) }
        rule.waitUntil(timeoutMillis = 3_000) { exists("osd-channels") }

        rule.onNodeWithTag("osd-channels").performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(1, backToChannels)
    }

    @Test
    fun focusReturnsToPlayerWhenOsdCloses() {
        rule.onNodeWithTag("player-root").performKeyInput { pressKey(Key.DirectionCenter) }
        rule.waitUntil(timeoutMillis = 3_000) { exists("osd-channels") }

        rule.runOnIdle { viewModel.hideOsd() }

        rule.waitUntil(timeoutMillis = 3_000) { focused("player-root") }
        rule.onNodeWithTag("player-root").assertIsFocused()
        assertTrue(!exists("osd-channels"))
    }

    /**
     * Birçok Android TV kumandasında CH+/CH- yerine medya "sonraki/önceki"
     * tuşu vardır. İkisi de kanal adımı olmalı; yutulup hiçbir şey yapmamak
     * kullanıcı için "kumanda bozuk" demektir.
     */
    @Test
    fun mediaNextAndPreviousStepChannels() {
        val root = rule.onNodeWithTag("player-root")

        root.performKeyInput { pressKey(Key.MediaNext) }
        root.performKeyInput { pressKey(Key.MediaPrevious) }

        assertEquals(listOf(1, -1), channelSteps.toList())
    }

    /**
     * Oynat/duraklat OSD'yi açmamalı: tuş doğrudan oynatıcıya gider. Aksi
     * hâlde her duraklatmada ekranın yarısı menüyle kaplanır.
     */
    @Test
    fun mediaPlayPauseDoesNotOpenOsd() {
        rule.onNodeWithTag("player-root").performKeyInput { pressKey(Key.MediaPlayPause) }
        rule.waitForIdle()

        assertTrue(!exists("osd-channels"))
    }

    /** Rehber verisi OSD'ye kadar gelir; bir zamanlar bu alanlar sabit metindi. */
    @Test
    fun guideFillsOsdSlots() {
        rule.onNodeWithTag("player-root").performKeyInput { pressKey(Key.Info) }
        rule.waitUntil(timeoutMillis = 3_000) { exists("osd-epg-now") }

        // Saat önekiyle birlikte yazıldığı için parça arama kullanılır.
        rule.onNodeWithTag("osd-epg-now").assertTextContains("Akşam Bülteni", substring = true)
        rule.onNodeWithTag("osd-epg-next").assertTextContains("Gece Sineması", substring = true)
    }

    /**
     * Rehber boşsa uydurma program yazılmaz: "Rehber yok" yazar. Eski davranış
     * her kanalda sabit "Yayın bilgisi yok" metni göstermekti.
     */
    @Test
    fun emptyGuideIsReportedAsMissing() {
        guide.value = NowNext()

        rule.onNodeWithTag("player-root").performKeyInput { pressKey(Key.Info) }
        rule.waitUntil(timeoutMillis = 3_000) { exists("osd-epg-now") }

        rule.onNodeWithTag("osd-epg-now").assertTextContains("Rehber yok", substring = true)
        rule.onNodeWithTag("osd-epg-next").assertTextContains("—", substring = true)
    }

    private fun program(title: String, startOffsetMs: Long) = EpgProgram(
        epgChannelId = 1,
        startAt = System.currentTimeMillis() + startOffsetMs,
        endAt = System.currentTimeMillis() + startOffsetMs + 3_600_000L,
        title = title,
    )

    private fun exists(tag: String): Boolean =
        rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun focused(tag: String): Boolean = runCatching {
        rule.onNodeWithTag(tag).assertIsFocused()
        true
    }.getOrDefault(false)

    private fun onMain(block: () -> Unit) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(block)
    }

    private inner class FakeChannelRepository : ChannelRepository {

        private val channel = Channel(
            id = CHANNEL_ID,
            playlistId = 1,
            remoteId = "1",
            name = "TRT 1",
            groupName = "Ulusal",
        )

        override fun groups(): Flow<List<GroupItem>> = flowOf(listOf(GroupItem("", "Tümü", 1)))

        override fun channels(filter: ChannelFilter): Flow<PagingData<Channel>> =
            flowOf(PagingData.from(listOf(channel)))

        override fun favoriteChannelIds(): Flow<Set<Long>> = flowOf(emptySet())

        override suspend fun byId(id: Long): Channel? = channel.takeIf { it.id == id }

        override suspend fun toggleFavorite(channel: Channel) = Unit

        override suspend fun hideChannel(channel: Channel) = Unit

        override suspend fun hideGroup(group: String) = Unit

        override suspend fun setNumber(channel: Channel, number: Int?) = Unit

        override suspend fun lastChannel(): Channel? = channel

        override suspend fun allChannels(limit: Int): List<Channel> = listOf(channel)

        override suspend fun recordWatch(channel: Channel, positionMs: Long, durationMs: Long) = Unit
    }

    private companion object {
        const val CHANNEL_ID = 7L
    }
}
