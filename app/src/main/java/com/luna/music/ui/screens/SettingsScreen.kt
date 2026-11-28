package com.luna.music.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luna.music.core.LocalServices
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrocompose.ListRow
import com.metrocompose.MetroPage
import com.metrocompose.MetroRegular
import com.metrocompose.MetroTheme
import com.luna.music.R
import com.luna.music.ui.nav.Screen
import com.luna.music.ui.nav.SettingsPage

/**
 * Settings as a page, for the ways in that are not the panorama: the home-screen tile's
 * `screen=Settings` extra, and a restored back stack that was inside settings when the process died.
 *
 * The same index the panorama's settings section shows, deliberately — there is one list of settings
 * pages in this app, and it should be the same list wherever you meet it.
 */
@Composable
fun SettingsScreen(onNavigate: (Screen) -> Unit) {
    val colors = MetroTheme.colors

    MetroPage(stringResource(R.string.overline_app), stringResource(R.string.section_settings)) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 32.dp)
        ) {
            SettingsPage.entries.forEach { page ->
                ListRow(
                    primary = stringResource(titleOf(page)),
                    secondary = subtitleOf(page)?.let { stringResource(it) },
                    onClick = { onNavigate(Screen.SettingsDetail(page)) }
                )
                if (page == SettingsPage.Hidden) RescanRow()
            }

            Spacer(Modifier.height(28.dp))
            Text(
                text = stringResource(R.string.settings_credit),
                color = colors.subtle,
                fontFamily = MetroRegular,
                fontSize = 15.sp,
                modifier = Modifier.padding(horizontal = 24.dp)
            )
        }
    }
}

/**
 * Looks for new music. Not a page but an action, and it sits in the settings index under "hidden" —
 * on this page and in the panorama's settings section alike — rather than in a section of the
 * panorama of its own. While a scan is running the row says so.
 */
@Composable
internal fun RescanRow() {
    val services = LocalServices.current
    val scanning by services.library.scanning.collectAsStateWithLifecycle()
    ListRow(
        primary = stringResource(if (scanning) R.string.library_scanning else R.string.row_rescan),
        secondary = stringResource(R.string.row_rescan_hint),
        onClick = { services.library.rescan() }
    )
}

/**
 * The name and the one-line description of each settings page, as resource ids.
 *
 * Ids rather than strings so both the panorama's section and this page can use them, and neither has
 * to be composable just to name a row.
 */
@StringRes
internal fun titleOf(page: SettingsPage): Int = when (page) {
    SettingsPage.Theme -> R.string.settings_theme
    SettingsPage.Interface -> R.string.settings_interface
    SettingsPage.Gestures -> R.string.settings_gestures
    SettingsPage.Equalizer -> R.string.settings_equalizer
    SettingsPage.LastFm -> R.string.settings_lastfm
    SettingsPage.Playback -> R.string.settings_playback
    SettingsPage.Library -> R.string.settings_library
    SettingsPage.Hidden -> R.string.settings_hidden
    SettingsPage.About -> R.string.settings_about
}

/**
 * Null where a row has nothing worth saying under its name — `about` is the one page whose contents
 * a caption can only restate, and `ListRow` then draws the name on its own.
 */
@StringRes
internal fun subtitleOf(page: SettingsPage): Int? = when (page) {
    SettingsPage.Theme -> R.string.settings_theme_hint
    SettingsPage.Interface -> R.string.settings_interface_hint
    SettingsPage.Gestures -> R.string.settings_gestures_hint
    SettingsPage.Equalizer -> R.string.settings_equalizer_hint
    SettingsPage.LastFm -> R.string.settings_lastfm_hint
    SettingsPage.Playback -> R.string.settings_playback_hint
    SettingsPage.Library -> R.string.settings_library_hint
    SettingsPage.Hidden -> R.string.settings_hidden_hint
    SettingsPage.About -> null
}
