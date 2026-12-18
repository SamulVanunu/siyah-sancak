package com.siyahsancak.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import dev.anon.novatv.app.common.NovaGraph
import dev.anon.novatv.app.common.ParentalGuardDialog
import dev.anon.novatv.app.common.ParentalGuardState
import dev.anon.novatv.app.common.PlayerRouteContent
import dev.anon.novatv.app.common.Routes
import dev.anon.novatv.app.common.rememberParentalGuard
import dev.anon.novatv.core.model.Channel
import dev.anon.novatv.core.model.ItemType
import dev.anon.novatv.core.model.Playlist
import dev.anon.novatv.core.player.PlaybackController
import dev.anon.novatv.core.settings.Appearance
import dev.anon.novatv.core.sync.SearchKind
import dev.anon.novatv.feature.epg.EpgRoutes
import dev.anon.novatv.feature.epg.EpgScreen
import dev.anon.novatv.feature.epg.EpgViewModel
import dev.anon.novatv.feature.epg.ReminderScheduler
import dev.anon.novatv.feature.library.LibraryRoutes
import dev.anon.novatv.feature.library.LibraryScreen
import dev.anon.novatv.feature.library.LibraryViewModel
import dev.anon.novatv.feature.library.SeriesDetailScreen
import dev.anon.novatv.feature.library.SeriesDetailViewModel
import dev.anon.novatv.feature.live.LiveScreen
import dev.anon.novatv.feature.live.LiveViewModel
import dev.anon.novatv.feature.player.ChannelStreamResolver
import dev.anon.novatv.feature.player.PlayerRoutes
import dev.anon.novatv.feature.player.PlayerViewModel
import dev.anon.novatv.feature.player.VodPlayerRoutes
import dev.anon.novatv.feature.player.VodRequest
import dev.anon.novatv.feature.playlists.PlaylistFormScreen
import dev.anon.novatv.feature.playlists.PlaylistFormViewModel
import dev.anon.novatv.feature.playlists.PlaylistsRoutes
import dev.anon.novatv.feature.playlists.PlaylistsScreen
import dev.anon.novatv.feature.playlists.PlaylistsViewModel
import dev.anon.novatv.feature.settings.ProfileViewModel
import dev.anon.novatv.feature.settings.ProfilesScreen
import dev.anon.novatv.feature.settings.SearchScreen
import dev.anon.novatv.feature.settings.SearchViewModel
import dev.anon.novatv.feature.settings.SettingsRoutes
import dev.anon.novatv.feature.settings.SettingsScreen
import dev.anon.novatv.feature.settings.SettingsViewModel
import dev.anon.novatv.ui.component.NovaLabel
import dev.anon.novatv.ui.component.NovaPanel
import dev.anon.novatv.ui.component.NovaPill
import dev.anon.novatv.ui.layout.LocalNovaWindow
import dev.anon.novatv.ui.layout.NovaGlyph
import dev.anon.novatv.ui.layout.NovaScaffold
import dev.anon.novatv.ui.layout.NovaTab
import dev.anon.novatv.ui.layout.NovaWindow
import dev.anon.novatv.ui.layout.windowClass
import dev.anon.novatv.ui.theme.NovaType
import java.time.Instant
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Telefon kabuğunun sekme kimlikleri. Bunlar rota değil gezinme durumudur:
 * her sekme bir kök rota açar, o rotadan açılan alt ekranlar sekmeden
 * bağımsız olarak geri yığınında yaşar.
 */
private object MobileTabs {
    const val LIVE = "live"
    const val GUIDE = "guide"
    const val LIBRARY = "library"
    const val MORE = "more"
}

/**
 * "Karargâh" menüsünün rotası. Sekme anahtarı [MobileTabs.MORE] ile karışmasın
 * diye ayrı bir dize; rota yalnız telefondadır, `Routes` (iki uygulamanın
 * ortak sabitleri) bu ekranı bilmez.
 */
private const val MORE_ROUTE = "more-menu"

/** Dört sekme: Yayın, Rehber, Arşiv, Karargâh. */
private val Tabs = listOf(
    NovaTab(key = MobileTabs.LIVE, label = "Yayın", testTag = "tab-live", glyph = NovaGlyph.Live),
    NovaTab(key = MobileTabs.GUIDE, label = "Rehber", testTag = "tab-guide", glyph = NovaGlyph.Guide),
    NovaTab(key = MobileTabs.LIBRARY, label = "Arşiv", testTag = "tab-library", glyph = NovaGlyph.Library),
    NovaTab(key = MobileTabs.MORE, label = "Karargâh", testTag = "tab-more", glyph = NovaGlyph.More),
)

/**
 * Telefon uygulamasının gezinme gövdesi.
 *
 * Rotalar TV'deki `NovaNavHost` ile aynıdır: aynı sabitler, aynı ViewModel
 * fabrikaları, aynı ekranlar. Fark yalnız kabukta — kök ekranlar
 * `NovaScaffold`'un verdiği boşluğa yerleşir; alt ekranlarda gezinme çubuğu
 * çizilmez ve içerik tam ekran kalır.
 *
 */
@Composable
fun MobileNavHost(graph: NovaGraph) {
    val navController = rememberNavController()
    val appearance by graph.preferences.appearance.collectAsStateWithLifecycle(
        initialValue = Appearance(),
    )
    val window = mobileWindow(LocalConfiguration.current.screenWidthDp)
    val parentalGuard = rememberParentalGuard(graph.profiles)
    val channelResolver = remember(graph) { GraphChannelResolver(graph) }

    // Açılış hedefi depodan bir kez çözülür; `NavHost` kurulmadan önce hazır
    // olmalı. Okuma düşerse `resolveStartInputs` "kaynak yok"a indirger, yani
    // ekran boş kalmaz: Canlı açılır ve kaynak çağrısı görünür. TV'deki
    // `NovaNavHost` da aynı yarışı aynı şekilde bekleyerek çözer.
    val startInputs by produceState<StartInputs?>(initialValue = null) {
        value = resolveStartInputs(graph)
    }
    val resolved = startInputs ?: return
    val startRoute = startDestination(resolved.hasSources, resolved.lastChannelRoute)
    // Kaynak sayısı akıştan okunur: kaynak eklenince boş açılış yüzeyi
    // kendiliğinden kalkar, tek seferlik bir bayrağa bağlı değildir. Akış
    // düşerse yukarıda çözülen değere dönülür — sorgu hatası ekranı çökertmez.
    // Akış `remember` ile bir kez kurulur: her yeniden çizimde yeni abonelik
    // açmak lint hatasıydı ve gereksiz sorgu üretiyordu.
    val hasSources = resolved.hasSources
    val sourceCountFlow = remember(graph, hasSources) {
        graph.playlists.observeAll()
            .map { playlists -> activeSourceCount(playlists) }
            .catch { emit(if (hasSources) 1 else 0) }
    }
    val sourceCount by sourceCountFlow.collectAsStateWithLifecycle(
        initialValue = if (hasSources) 1 else 0,
    )

    // Kök hedeflerde kabuk görünür; alt ekranlar tam ekran.
    val entry by navController.currentBackStackEntryAsState()
    val selectedTab = tabForRoute(entry?.destination?.route)

    // targetSdk 35 ile Android 15 kenardan kenara çizer: sistem çubukları
    // içeriğin üstüne biner. Oynatıcılar dışında içerik ve kabuk güvenli
    // alana yerleşir; oynatıcılar tam ekran kalır (video kenara ulaşmalı).
    // Alt çubuğu `NovaScaffold` alt kenara hizalar; navigasyon çubuğu payı
    // bir kez burada (kabuğun dışında) verilir, içerikte tekrarlanmaz.
    val fullBleed = isFullBleedRoute(entry?.destination?.route)
    val insets = WindowInsets.safeDrawing
    val chromeModifier = if (fullBleed) {
        Modifier.fillMaxSize()
    } else {
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(insets)
    }

    // Sistem Geri: sekme kökünden ve alt ekrandan çıkmak yığını boşaltmaz.
    // Canlı yığında kalan tek giriş olduğunda Geri uygulamadan çıkar; bunun
    // için geri çağrısını etkin bırakmayız, etkinlik varsayılanı işler.
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    DisposableEffect(backDispatcher, selectedTab) {
        val dispatcher = backDispatcher ?: return@DisposableEffect onDispose {}
        val callback: OnBackPressedCallback? = if (selectedTab == null) {
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    // Oynatıcı açılış hedefiyse yığında altında giriş yoktur;
                    // Geri'yi Canlı'ya bağlar.
                    navController.backToLiveOrPop()
                }
            }
        } else if (selectedTab != MobileTabs.LIVE) {
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    // Ayarlar "Karargâh" sekmesinin üstünde durur: Geri önce menüye
                    // döner. Sekme kökündeyken Geri Canlı'ya iner. Tek adımda
                    // Canlı'ya inmek menüyü atlıyordu.
                    val route = navController.currentDestination?.route
                    if (route !in TabRoots && navController.popBackStack()) return
                    navController.backToTabRoot(MobileTabs.LIVE)
                }
            }
        } else {
            null
        }
        callback?.let(dispatcher::addCallback)
        onDispose { callback?.remove() }
    }

    // Kabuk sınıfı bir kez sabitlenir ve ağacın tamamına verilir: alt
    // ekranlar `rememberNovaWindow()` çağırsa da `rememberNovaSpacing()`
    // kullansa da `Expanded`'a çıkmaz. Tek tek çağrı yerlerine bırakıldığında
    // beş ekran ham sınıfı okuyup televizyon gövdesini çiziyordu.
    CompositionLocalProvider(LocalNovaWindow provides window) {
        if (selectedTab != null) {
            // Alt çubuğun kendi payı `NovaScaffold`'tan gelir; navigasyon çubuğu
            // inset'i yalnız kabuğa eklenir, içeriğe ikinci kez eklenmez.
            Box(modifier = chromeModifier) {
                NovaScaffold(
                    window = window,
                    tabs = Tabs,
                    selected = selectedTab,
                    onSelect = navController::openTab,
                ) { padding ->
                    MobileGraph(
                        graph = graph,
                        navController = navController,
                        appearance = appearance,
                        channelResolver = channelResolver,
                        parentalGuard = parentalGuard,
                        startRoute = startRoute,
                        needsSourceOnboarding = needsSourceOnboarding(sourceCount),
                        // Sekme kökü: boşluk yalnız kabuktan gelir.
                        contentModifier = Modifier.fillMaxSize().padding(padding),
                        window = window,
                    )
                }
            }
        } else {
            Box(modifier = chromeModifier) {
                MobileGraph(
                    graph = graph,
                    navController = navController,
                    appearance = appearance,
                    channelResolver = channelResolver,
                    parentalGuard = parentalGuard,
                    startRoute = startRoute,
                    needsSourceOnboarding = needsSourceOnboarding(sourceCount),
                    contentModifier = Modifier.fillMaxSize(),
                    window = window,
                )
            }
        }

        ParentalGuardDialog(parentalGuard, touch = true)
    }
}

@Composable
private fun MobileGraph(
    graph: NovaGraph,
    navController: NavHostController,
    appearance: Appearance,
    channelResolver: ChannelStreamResolver,
    parentalGuard: ParentalGuardState,
    startRoute: String,
    needsSourceOnboarding: Boolean,
    contentModifier: Modifier,
    window: NovaWindow,
) {

    NavHost(navController = navController, startDestination = startRoute) {
        composable(Routes.LIVE) {
            val viewModel: LiveViewModel = viewModel(
                factory = LiveViewModel.factory(graph.channels, graph.preferences),
            )
            val state by viewModel.state.collectAsStateWithLifecycle()
            val channels = viewModel.channels.collectAsLazyPagingItems()
            // Boş açılış yüzeyi mobil rotaya sarılır: `LiveScreen`'in
            // imzası ve TV yolu değişmez. Yüzey görünürken `LiveScreen`
            // hiç kurulmaz; arkada etkin bir liste bırakılmaz.
            SourceOnboardingGate(
                visible = needsSourceOnboarding,
                graph = graph,
                navController = navController,
                modifier = contentModifier,
            ) {
                LiveScreen(
                    state = state,
                    channels = channels,
                    onSelectGroup = viewModel::selectGroup,
                    onQueryChange = viewModel::setQuery,
                    onToggleFavorites = viewModel::toggleFavoritesOnly,
                    onToggleGrid = viewModel::toggleGrid,
                    onChannelClick = { channel -> navController.navigate(PlayerRoutes.of(channel.id)) },
                    onToggleFavorite = viewModel::toggleFavorite,
                    onHideChannel = viewModel::hideChannel,
                    onHideGroup = viewModel::hideGroup,
                    onSetNumber = viewModel::setNumber,
                    onChannelFocused = viewModel::onChannelFocused,
                    onOpenPlaylists = { navController.navigate(PlaylistsRoutes.LIST) },
                    onOpenGuide = { navController.navigate(EpgRoutes.of()) },
                    onOpenLibrary = { navController.navigate(LibraryRoutes.ROUTE) },
                    onOpenSearch = { navController.navigate(SettingsRoutes.SEARCH) },
                    onOpenSettings = { navController.navigate(SettingsRoutes.SETTINGS) },
                    nowNext = graph.epg,
                    window = window,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        composable(MORE_ROUTE) {
            MobileMoreScreen(
                onSearch = { navController.navigate(SettingsRoutes.SEARCH) },
                onSources = { navController.navigate(PlaylistsRoutes.LIST) },
                onProfiles = { navController.navigate(SettingsRoutes.PROFILES) },
                onSettings = { navController.navigate(SettingsRoutes.SETTINGS) },
                modifier = contentModifier,
            )
        }

        composable(
            route = EpgRoutes.PATTERN,
            arguments = listOf(
                navArgument("day") {
                    type = NavType.IntType
                    defaultValue = 0
                },
            ),
        ) {
            val context = LocalContext.current
            val reminders = remember(context) { ReminderScheduler(context) }
            val viewModel: EpgViewModel = viewModel(
                factory = EpgViewModel.factory(
                    repository = graph.epg,
                    preferences = graph.preferences,
                    reminders = reminders,
                ),
            )
            val state by viewModel.state.collectAsStateWithLifecycle()
            EpgScreen(
                state = state,
                onSelectDay = viewModel::selectDay,
                onRefresh = { viewModel.refresh(force = true) },
                onBack = { navController.backToTabRoot(MobileTabs.LIVE) },
                onWatchChannel = { channel ->
                    parentalGuard.requestRating(null, channel.name) {
                        navController.navigate(PlayerRoutes.of(channel.id))
                    }
                },
                onWatchCatchup = { channel, program ->
                    val minutes = ((program.endAt - program.startAt) / 60_000L)
                        .toInt()
                        .coerceIn(1, 6 * 60)
                    parentalGuard.requestRating(program.rating, program.title) {
                        navController.navigate(
                            PlayerRoutes.catchup(channel.id, program.startAt, minutes),
                        )
                    }
                },
                onToggleReminder = viewModel::toggleReminder,
                window = window,
            )
        }

        composable(LibraryRoutes.ROUTE) {
            val viewModel: LibraryViewModel = viewModel(
                factory = LibraryViewModel.factory(graph.library, graph.preferences),
            )
            val state by viewModel.state.collectAsStateWithLifecycle()
            val movies = viewModel.movies.collectAsLazyPagingItems()
            val series = viewModel.series.collectAsLazyPagingItems()
            LibraryScreen(
                state = state,
                movies = movies,
                series = series,
                onSelectTab = viewModel::selectTab,
                onQueryChange = viewModel::setQuery,
                onGenreChange = viewModel::setGenre,
                onYearChange = viewModel::setYear,
                onClearFilters = viewModel::clearFilters,
                onRefresh = { viewModel.refresh(showMessage = true) },
                onPlayMovie = { movie ->
                    parentalGuard.requestScore(movie.rating, movie.name) {
                        navController.navigate(VodPlayerRoutes.movie(movie.id))
                    }
                },
                onOpenSeries = { seriesItem ->
                    navController.navigate(LibraryRoutes.series(seriesItem.id))
                },
                onContinue = { item ->
                    val seriesId = item.seriesId
                    when {
                        item.itemType == ItemType.MOVIE ->
                            navController.navigate(VodPlayerRoutes.movie(item.itemId))
                        seriesId != null ->
                            navController.navigate(
                                VodPlayerRoutes.episode(seriesId, item.itemId),
                            )
                    }
                },
                onToggleFavorite = viewModel::toggleFavorite,
                onBack = { navController.backToTabRoot(MobileTabs.LIVE) },
                window = window,
            )
        }

        composable(
            route = LibraryRoutes.SERIES_PATTERN,
            arguments = listOf(
                navArgument(LibraryRoutes.ARG_SERIES_ID) { type = NavType.LongType },
            ),
        ) { entry ->
            val seriesId = entry.arguments?.getLong(LibraryRoutes.ARG_SERIES_ID) ?: -1L
            val viewModel: SeriesDetailViewModel = viewModel(
                factory = SeriesDetailViewModel.factory(graph.library, seriesId),
            )
            val state by viewModel.state.collectAsStateWithLifecycle()
            SeriesDetailScreen(
                state = state,
                onSelectSeason = viewModel::selectSeason,
                onPlayEpisode = { episode ->
                    navController.navigate(VodPlayerRoutes.episode(seriesId, episode.id))
                },
                onToggleFavorite = viewModel::toggleFavorite,
                onBack = { navController.popBackStack() },
                window = window,
            )
        }

        composable(PlaylistsRoutes.LIST) {
            val viewModel: PlaylistsViewModel = viewModel(
                factory = PlaylistsViewModel.factory(
                    graph.playlists,
                    graph.syncEngine,
                    graph.syncScheduler,
                ),
            )
            val state by viewModel.state.collectAsStateWithLifecycle()
            PlaylistsScreen(
                state = state,
                onAdd = { navController.navigate(PlaylistsRoutes.form()) },
                onEdit = { playlist -> navController.navigate(PlaylistsRoutes.form(playlist.id)) },
                onRefresh = viewModel::refresh,
                onToggleActive = { playlist -> viewModel.setActive(playlist, !playlist.isActive) },
                onMoveUp = { playlist -> viewModel.move(playlist, -1) },
                onMoveDown = { playlist -> viewModel.move(playlist, 1) },
                onDelete = viewModel::delete,
                onBackToLive = { navController.popBackStack(Routes.LIVE, false) },
                window = window,
            )
        }

        composable(
            route = PlaylistsRoutes.FORM,
            arguments = listOf(
                navArgument("playlistId") {
                    type = NavType.LongType
                    defaultValue = -1L
                },
            ),
        ) { entry ->
            val playlistId = entry.arguments?.getLong("playlistId")?.takeIf { it > 0 }
            val viewModel: PlaylistFormViewModel = viewModel(
                factory = PlaylistFormViewModel.factory(
                    graph.playlists,
                    playlistId,
                    graph.registry,
                    provisioner = graph.provisioning,
                ),
            )
            val state by viewModel.state.collectAsStateWithLifecycle()
            PlaylistFormScreen(
                state = state,
                onName = viewModel::setName,
                onType = viewModel::setType,
                onUrl = viewModel::setUrl,
                onUsername = viewModel::setUsername,
                onPassword = viewModel::setPassword,
                onEpgUrl = viewModel::setEpgUrl,
                onUserAgent = viewModel::setUserAgent,
                onReferer = viewModel::setReferer,
                onSyncInterval = viewModel::setSyncInterval,
                onCode = viewModel::setCode,
                onResolveCode = viewModel::resolveCode,
                onTest = viewModel::test,
                onSave = viewModel::save,
                onBack = { navController.popBackStack() },
                onSaved = { id ->
                    // Kaynak eklenince kanallar hemen gelsin; senkron ekran
                    // kapansa da uygulama kapsamında sürer.
                    graph.syncEngine.requestSync(id)
                    navController.popBackStack()
                },
                window = window,
            )
        }

        composable(
            route = PlayerRoutes.PATTERN,
            arguments = listOf(
                navArgument(PlayerRoutes.ARG_CHANNEL_ID) { type = NavType.LongType },
                navArgument(PlayerRoutes.ARG_CATCHUP_START) {
                    type = NavType.LongType
                    defaultValue = -1L
                },
                navArgument(PlayerRoutes.ARG_CATCHUP_MINUTES) {
                    type = NavType.IntType
                    defaultValue = 0
                },
            ),
        ) { entry ->
            val channelId = entry.arguments?.getLong(PlayerRoutes.ARG_CHANNEL_ID) ?: -1L
            val catchupStart = entry.arguments?.getLong(PlayerRoutes.ARG_CATCHUP_START) ?: -1L
            val catchupMinutes = entry.arguments?.getInt(PlayerRoutes.ARG_CATCHUP_MINUTES) ?: 0
            val controller = rememberPlayerController()
            val viewModel: PlayerViewModel = viewModel(
                factory = PlayerViewModel.factory(
                    playbackController = controller,
                    repository = graph.channels,
                    resolver = channelResolver,
                    preferenceStore = graph.preferences,
                    epg = graph.epg,
                ),
            )
            LaunchedEffect(channelId, catchupStart, catchupMinutes) {
                viewModel.open(channelId, catchupStart, catchupMinutes)
            }
            PlayerRouteContent(
                controller = controller,
                viewModel = viewModel,
                sleepMinutes = appearance.sleepMinutes,
                autoFrameRate = appearance.autoFrameRate,
                // Oynatıcıyı açan sekmeye dön; oynatıcı açılış hedefiyse Canlı'ya geç.
                onBack = { navController.backToLiveOrPop() },
                touch = true,
            )
        }

        composable(
            route = VodPlayerRoutes.PATTERN,
            arguments = listOf(
                navArgument(VodPlayerRoutes.ARG_MOVIE_ID) {
                    type = NavType.LongType
                    defaultValue = -1L
                },
                navArgument(VodPlayerRoutes.ARG_SERIES_ID) {
                    type = NavType.LongType
                    defaultValue = -1L
                },
                navArgument(VodPlayerRoutes.ARG_EPISODE_ID) {
                    type = NavType.LongType
                    defaultValue = -1L
                },
            ),
        ) { entry ->
            val movieId = entry.arguments?.getLong(VodPlayerRoutes.ARG_MOVIE_ID) ?: -1L
            val seriesId = entry.arguments?.getLong(VodPlayerRoutes.ARG_SERIES_ID) ?: -1L
            val episodeId = entry.arguments?.getLong(VodPlayerRoutes.ARG_EPISODE_ID) ?: -1L
            val controller = rememberPlayerController()
            val viewModel: PlayerViewModel = viewModel(
                factory = PlayerViewModel.factory(
                    playbackController = controller,
                    repository = graph.channels,
                    resolver = channelResolver,
                    preferenceStore = graph.preferences,
                    epg = graph.epg,
                ),
            )
            LaunchedEffect(movieId, seriesId, episodeId) {
                if (movieId > 0) {
                    val movie = graph.library.movie(movieId) ?: return@LaunchedEffect
                    val startAt = graph.library.resumePosition(ItemType.MOVIE, movie.id)
                    viewModel.openVod(
                        VodRequest(
                            title = movie.name,
                            startPositionMs = startAt,
                            resolve = { graph.library.movieStream(movie) },
                            onProgress = { position, duration ->
                                graph.library.recordWatch(
                                    ItemType.MOVIE,
                                    movie.id,
                                    position,
                                    duration,
                                )
                            },
                        ),
                    )
                } else if (seriesId > 0 && episodeId > 0) {
                    val detail = graph.library.seriesDetail(seriesId).first() ?: return@LaunchedEffect
                    val episode = detail.episodes.firstOrNull { it.id == episodeId }
                        ?: return@LaunchedEffect
                    val startAt = graph.library.resumePosition(ItemType.EPISODE, episode.id)
                    viewModel.openVod(
                        VodRequest(
                            title = detail.series.name + " · " + episode.title,
                            startPositionMs = startAt,
                            resolve = { graph.library.episodeStream(seriesId, episode) },
                            onProgress = { position, duration ->
                                graph.library.recordWatch(
                                    ItemType.EPISODE,
                                    episode.id,
                                    position,
                                    duration,
                                )
                            },
                        ),
                    )
                }
            }
            PlayerRouteContent(
                controller = controller,
                viewModel = viewModel,
                sleepMinutes = appearance.sleepMinutes,
                autoFrameRate = appearance.autoFrameRate,
                // Oynatıcıyı açan sekmeye dön.
                onBack = { navController.popBackStack() },
                touch = true,
            )
        }

        composable(SettingsRoutes.SETTINGS) {
            val context = LocalContext.current
            val viewModel: SettingsViewModel = viewModel(
                factory = SettingsViewModel.factory(preferences = graph.preferences, crashLog = graph.crashLog),
            )
            val state by viewModel.state.collectAsStateWithLifecycle()
            SettingsScreen(
                state = state,
                onDark = viewModel::setDark,
                onTypeScale = viewModel::setTypeScale,
                onClock24h = viewModel::setClock24h,
                onEpgRowHeight = viewModel::setEpgRowHeight,
                onEpgWindowDays = viewModel::setEpgWindowDays,
                onAutoFrameRate = viewModel::setAutoFrameRate,
                // Telefonda açılışta başlatma yok: üstte gösterme izni isteyen
                // bir davranış Play'de gerekçelendirilemez (tasarım §15).
                showAutoStart = false,
                onAutoStart = viewModel::setAutoStart,
                onSleepMinutes = viewModel::setSleepMinutes,
                onDnsMode = viewModel::setDnsMode,
                onClearCrash = viewModel::clearCrashReport,
                onProfiles = { navController.navigate(SettingsRoutes.PROFILES) },
                onSearch = { navController.navigate(SettingsRoutes.SEARCH) },
                onBack = { navController.backToTabRoot(MobileTabs.LIVE) },
                window = window,
            )
        }

        composable(SettingsRoutes.PROFILES) {
            val viewModel: ProfileViewModel = viewModel(
                factory = ProfileViewModel.factory(graph.profiles),
            )
            val state by viewModel.state.collectAsStateWithLifecycle()
            ProfilesScreen(
                state = state,
                onSelect = viewModel::select,
                onSubmitPin = viewModel::submitPin,
                onCancelPin = viewModel::cancelPin,
                onAdd = viewModel::add,
                onUpdate = viewModel::update,
                onRemovePin = viewModel::removePin,
                onDelete = viewModel::delete,
                onBack = { navController.popBackStack() },
                window = window,
            )
        }

        composable(SettingsRoutes.SEARCH) {
            val viewModel: SearchViewModel = viewModel(
                factory = SearchViewModel.factory(graph.search),
            )
            val state by viewModel.state.collectAsStateWithLifecycle()
            SearchScreen(
                state = state,
                onQuery = viewModel::setQuery,
                onFilter = viewModel::setFilter,
                onSelect = { hit ->
                    when (hit.kind) {
                        SearchKind.CHANNEL -> navController.navigate(PlayerRoutes.of(hit.id))
                        SearchKind.MOVIE -> navController.navigate(VodPlayerRoutes.movie(hit.id))
                        SearchKind.SERIES -> navController.navigate(LibraryRoutes.series(hit.id))
                        SearchKind.PROGRAM -> if (hit.id > 0) {
                            navController.navigate(PlayerRoutes.of(hit.id))
                        }
                    }
                },
                onBack = { navController.popBackStack() },
                window = window,
            )
        }
    }
}

/**
 * Canlı sekmesindeki boş açılış yüzeyi.
 *
 * Kaynak yokken `LiveScreen` hiç kurulmaz: altında etkin ama görünmez bir
 * kanal listesi bırakmak, panelin kapatmadığı yerlerden satır ve arama
 * alanının dokunulması demekti. Bunun yerine ekranın tamamı bu yüzey olur;
 * kaynak eklenince yüzey kalkar ve `content()` normal `LiveScreen` olarak
 * açılır. Tek eylem kaynak eklemektir (`PlaylistsRoutes.form()`).
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SourceOnboardingGate(
    visible: Boolean,
    graph: NovaGraph,
    navController: NavHostController,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (!visible) {
        content()
        return
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        NovaPanel(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("source-onboarding"),
            width = Dp.Unspecified,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                NovaLabel("Kaynak")
                Text(text = "Henüz kaynak yok", style = NovaType.Title)
                Text(
                    text = "Kanal listesi eklemek için bir kaynak gerekir.",
                    style = NovaType.BodyMuted,
                )
            }
            NovaPill(
                label = "Kaynak ekle",
                onClick = { navController.navigate(PlaylistsRoutes.form()) },
                accent = true,
                testTag = "onboarding-add-source",
            )
        }
    }
}

/** Akış çözümleyicisini grafiğe bağlar; TV'dekiyle aynı sözleşme. */
private class GraphChannelResolver(private val graph: NovaGraph) : ChannelStreamResolver {
    override suspend fun resolve(channel: Channel) = graph.streamResolver.resolve(channel)

    override suspend fun resolveCatchup(channel: Channel, at: Instant, minutes: Int) =
        graph.streamResolver.resolveCatchupStream(channel, at, minutes)
}

/**
 * Oynatıcı rotaları güvenli alanı aşar: video sistem çubuklarının altına
 * kadar uzanır ve bu ekranlar zaten gezinme çubuğu çizmez.
 */
private fun isFullBleedRoute(route: String?): Boolean = when (route) {
    PlayerRoutes.PATTERN,
    VodPlayerRoutes.PATTERN,
    -> true
    else -> false
}

/**
 * Açılış hedefi: kaynak yoksa her zaman Canlı. Kaynak varken son izlenen
 * kanalın rotası varsa oradan devam edilir.
 *
 * Kaynak yokken son kanal rotası yok sayılır: geçmiş silinmiş bir kaynağın
 * kanalını işaret edebilir ve oynatıcı boş açılır.
 */
internal fun startDestination(hasSources: Boolean, lastChannelRoute: String?): String =
    if (hasSources && lastChannelRoute != null) lastChannelRoute else Routes.LIVE

/**
 * Boş açılış yönlendirmesi gerekiyor mu: hiç kaynak yokken Canlı ekranı
 * kanal yerine kaynak ekleme çağrısı gösterir.
 *
 * Girdi "kaynak var mı" değil, kaynak **sayısı**: boolean bir parametre
 * çağrı yerinde `== 0` ile beslenip ters çevrilebiliyordu ve yüzey hiç
 * görünmüyordu. Sayıyı almak o hatayı tip düzeyinde kapatır.
 */
internal fun needsSourceOnboarding(sourceCount: Int): Boolean = sourceCount == 0

/**
 * Kullanılabilir kaynak sayısı: yalnız etkin listeler sayılır, çünkü kanallar
 * da yalnız etkin listelerden gelir. Açılış kararı ve boş açılış yüzeyi aynı
 * kuralı buradan okur; iki yerde ayrışmaz.
 */
internal fun activeSourceCount(playlists: List<Playlist>): Int = playlists.count { it.isActive }

/**
 * Açılış kararının girdileri. İkisi de depodan bir kez okunur; okuma
 * başarısız olursa navigasyon çökmesin diye "kaynak yok, Canlı"ya düşülür.
 */
private data class StartInputs(val hasSources: Boolean, val lastChannelRoute: String?)

private suspend fun resolveStartInputs(graph: NovaGraph): StartInputs = runCatching {
    val hasSources = activeSourceCount(graph.playlists.observeAll().first()) > 0
    val route = if (hasSources) PlayerRoutes.lastWatched(graph.channels) else null
    StartInputs(hasSources = hasSources, lastChannelRoute = route)
}.getOrElse { StartInputs(hasSources = false, lastChannelRoute = null) }

/** Sekme kökleri; Geri bunlardan Canlı'ya iner. */
private val TabRoots = setOf(
    Routes.LIVE,
    EpgRoutes.PATTERN,
    LibraryRoutes.ROUTE,
    MORE_ROUTE,
)

/** Rota → sekme eşlemesi; alt ekranlar (oynatıcı, detay, form) `null`. */
internal fun tabForRoute(route: String?): String? = when (route) {
    Routes.LIVE -> MobileTabs.LIVE
    EpgRoutes.PATTERN -> MobileTabs.GUIDE
    LibraryRoutes.ROUTE -> MobileTabs.LIBRARY
    MORE_ROUTE -> MobileTabs.MORE
    // Ayarlar menüden açılır; menüye bağlı olduğu için "Karargâh" sekmesi seçili kalır.
    SettingsRoutes.SETTINGS -> MobileTabs.MORE
    else -> null
}

/**
 * Mobil kabuğun pencere sınıfı: en fazla `Medium`.
 *
 * TV gövdeleri tv-material'ın `ClickableSurface`'ını kullanır ve yalnız
 * kumandayla çalışır — parmak dokunuşunu yutar. Telefon yatayda 891 dp'ye
 * çıkıyor ve `Expanded` sınıfına düşüyordu; kütüphane posteri, canlı kanal
 * satırı ve EPG satırı dokunmayla açılmıyordu. Expanded yalnız televizyon
 * uygulamasının düzenidir. Kabuk, sınıfı ağacın tamamına `LocalNovaWindow`
 * ile verir; kompakt gövdeler içeriği kendi `CompactContentMaxWidth`
 * sınırlarında tutar.
 */
internal fun touchWindow(window: NovaWindow): NovaWindow =
    if (window == NovaWindow.Expanded) NovaWindow.Medium else window

/** Kabuğun kullandığı sınıf: genişlikten okuyup sınırlar. Tek kapı, tek kural. */
internal fun mobileWindow(widthDp: Int): NovaWindow = touchWindow(windowClass(widthDp))

/**
 * Sekme dokunuşu: standart alt gezinti deseni. Yığın her zaman
 * `[Canlı, geçerli sekme]`; sekme durumu `saveState` ile korunup
 * `restoreState` ile geri gelir. Hedef zaten üstteyse bir şey yapılmaz.
 */
private fun NavHostController.openTab(key: String) {
    val destination = when (key) {
        MobileTabs.LIVE -> Routes.LIVE
        MobileTabs.GUIDE -> EpgRoutes.of()
        MobileTabs.LIBRARY -> LibraryRoutes.ROUTE
        MobileTabs.MORE -> MORE_ROUTE
        else -> return
    }
    if (currentDestination?.route == destination) return
    navigate(destination) {
        popUpTo(Routes.LIVE) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/**
 * Oynatıcıdan çıkış: normalde yığından bir adım iner. Oynatıcı açılış hedefi
 * olduğunda (son izlenen kanal) yığında altında hiçbir giriş yoktur ve
 * `popBackStack()` sessizce `false` döner — "‹ Kanal" ile sistem Geri hiçbir
 * şey yapmıyordu. O durumda Canlı köküne geçilir; yığın yeniden kurulur.
 */
private fun NavHostController.backToLiveOrPop() {
    if (popBackStack()) return
    navigate(Routes.LIVE) {
        popUpTo(graph.findStartDestination().id) { inclusive = true }
        launchSingleTop = true
    }
}

/**
 * Kök ekranın "Canlı" düğmesi: Canlı'nın üstündeki her şeyi (sekme kökü
 * dahil) kapatır ve Canlı'ya döner. Kök ekran asla yığından düşmez.
 */
private fun NavHostController.backToTabRoot(key: String) {
    val root = when (key) {
        MobileTabs.LIVE -> Routes.LIVE
        else -> return
    }
    popBackStack(root, false)
}

@Composable
private fun rememberPlayerController(): PlaybackController {
    val context = LocalContext.current
    val controller = remember { PlaybackController(context) }
    DisposableEffect(controller) {
        onDispose { controller.release() }
    }
    return controller
}
