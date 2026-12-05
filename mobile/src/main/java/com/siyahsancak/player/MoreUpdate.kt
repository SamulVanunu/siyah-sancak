package com.siyahsancak.player

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.anon.novatv.app.common.NovaApplication

/**
 * "Karargâh" ekranının güncelleme bölümü.
 *
 * Kendi dağıtım kanalımız: sürüm GitHub'dan denetlenir, APK indirilir, SHA-256
 * doğrulanır ve sistem kurulum ekranına verilir. Sessiz kurulum yok; onay
 * her zaman kullanıcıda.
 */
@Composable
fun MoreUpdate(modifier: Modifier = Modifier) {
    val app = LocalContext.current.applicationContext as Application
    val graph = (app as NovaApplication).graph
    val viewModel: MobileUpdateViewModel = viewModel(
        factory = MobileUpdateViewModel.factory(app, graph),
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.check() }
    // İzin ekranından dönüşte yarım kalan kurulum sürer.
    LifecycleResumeEffect(Unit) {
        viewModel.resumeInstall()
        onPauseOrDispose { }
    }
    // `modifier` bölümü konumlandırır; `Section` kendi boşluğunu kendisi verir.
    Column(modifier = modifier) {
        MobileUpdateSection(
            state = state,
            versionName = viewModel.versionName,
            onCheck = { viewModel.check(force = true) },
            onInstall = viewModel::install,
        )
    }
}
