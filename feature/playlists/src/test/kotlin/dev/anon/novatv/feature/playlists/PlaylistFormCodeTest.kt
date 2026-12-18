package dev.anon.novatv.feature.playlists

import dev.anon.novatv.core.model.Credentials
import dev.anon.novatv.core.model.Playlist
import dev.anon.novatv.core.model.PlaylistType
import dev.anon.novatv.core.model.SourceAccount
import dev.anon.novatv.core.source.ProvisionCodeNotFoundException
import dev.anon.novatv.core.source.ProvisionedSource
import dev.anon.novatv.core.source.SourceProvisioner
import dev.anon.novatv.core.sync.PlaylistRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistFormCodeTest {

    private val repository = FakePlaylists()

    private val xtream = ProvisionedSource(
        type = PlaylistType.XTREAM,
        name = "Sağlayıcı",
        url = "http://panel:8080",
        credentials = Credentials("u1", "p1"),
        epgUrl = null,
        userAgent = "Ozel/1.0",
        referer = null,
    )

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun form(provisioner: SourceProvisioner?) = PlaylistFormViewModel(
        repository = repository,
        testConnection = { _, _ -> SourceAccount(status = "Active") },
        provisioner = provisioner,
    )

    @Test
    fun codeFieldIsHiddenWithoutServer() {
        assertFalse(form(provisioner = null).state.value.codeEnabled)
    }

    @Test
    fun resolvedCodeFillsTheFormAndIsSavedWithTheSource() {
        var asked: String? = null
        val vm = form { code -> asked = code; xtream }

        vm.setCode(" ss 7k2p ")
        vm.resolveCode()

        val state = vm.state.value
        assertEquals("SS7K2P", asked)
        assertEquals("SS7K2P", state.provisionCode)
        assertEquals(PlaylistType.XTREAM, state.type)
        assertEquals("Sağlayıcı", state.name)
        assertEquals("http://panel:8080", state.url)
        assertEquals("u1", state.username)
        assertEquals("p1", state.password)
        assertEquals("Ozel/1.0", state.userAgent)
        assertTrue(state.canSave)

        vm.save()

        assertEquals(1L, vm.state.value.savedId)
        assertEquals(mapOf(1L to "SS7K2P"), repository.codes)
        assertEquals(Credentials("u1", "p1"), repository.credentials[1L])
    }

    @Test
    fun userNameIsKeptWhenAlreadyTyped() {
        val vm = form { xtream }
        vm.setName("Salon")
        vm.setCode("ABCD12")
        vm.resolveCode()

        assertEquals("Salon", vm.state.value.name)
    }

    @Test
    fun changingTheCodeDropsTheOldBinding() {
        val vm = form { xtream }
        vm.setCode("ABCD12")
        vm.resolveCode()
        assertEquals("ABCD12", vm.state.value.provisionCode)

        vm.setCode("abcd12")
        assertEquals("ABCD12", vm.state.value.provisionCode)

        vm.setCode("")
        assertNull(vm.state.value.provisionCode)
    }

    @Test
    fun unknownCodeShowsReadableError() {
        val vm = form { throw ProvisionCodeNotFoundException() }
        vm.setCode("ABCD12")
        vm.resolveCode()

        val state = vm.state.value
        assertEquals("Kod bulunamadı — harfleri denetleyin", state.error)
        assertFalse(state.resolving)
        assertNull(state.provisionCode)
    }

    private class FakePlaylists : PlaylistRepository {
        val rows = MutableStateFlow<List<Playlist>>(emptyList())
        val credentials = mutableMapOf<Long, Credentials>()
        val codes = mutableMapOf<Long, String>()

        override fun observeAll(): Flow<List<Playlist>> = rows
        override suspend fun add(playlist: Playlist, credentials: Credentials): Long {
            val id = (rows.value.maxOfOrNull { it.id } ?: 0L) + 1
            rows.value = rows.value + playlist.copy(id = id)
            this.credentials[id] = credentials
            return id
        }
        override suspend fun update(playlist: Playlist) {
            rows.value = rows.value.map { if (it.id == playlist.id) playlist else it }
        }
        override suspend fun updateCredentials(id: Long, credentials: Credentials) {
            this.credentials[id] = credentials
        }
        override suspend fun remove(id: Long) {
            rows.value = rows.value.filterNot { it.id == id }
        }
        override suspend fun load(id: Long): Pair<Playlist, Credentials?> =
            rows.value.first { it.id == id } to credentials[id]
        override suspend fun setProvisionCode(id: Long, code: String?) {
            if (code == null) codes.remove(id) else codes[id] = code
        }
    }
}
