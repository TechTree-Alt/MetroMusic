package com.luna.music.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luna.music.R
import com.luna.music.core.LocalServices
import com.luna.music.data.media.Tags
import com.luna.music.ui.components.MetroSuggestBox
import com.luna.music.ui.components.MetroTextBox
import com.metrocompose.MetroEmptyNote
import com.metrocompose.MetroPage

/**
 * Editing one song's tags, from "edit info" in its long-press menu.
 *
 * The album editor's sibling, for the fields that belong to a track rather than to a record: its
 * title, its own artist credit and its number, as well as the album fields — which here change this
 * one file only, the way fixing a single mistagged song wants. Written into the file itself by
 * [TagEditPage], so the change is seen by every app and survives a rescan.
 */
@Composable
fun TrackEditScreen(trackId: Long, onDone: () -> Unit) {
    val services = LocalServices.current
    val library by services.library.library.collectAsStateWithLifecycle()
    val track = library.track(trackId)

    if (track == null) {
        MetroPage(stringResource(R.string.overline_app), stringResource(R.string.track_edit)) {
            MetroEmptyNote(stringResource(R.string.track_edit_gone))
        }
        return
    }

    val currentNumber = track.displayTrackNo.takeIf { it > 0 }?.toString().orEmpty()
    val currentYear = track.year.takeIf { it > 0 }?.toString().orEmpty()

    var title by remember(track.id) { mutableStateOf(track.title) }
    var artist by remember(track.id) { mutableStateOf(track.artist) }
    var album by remember(track.id) { mutableStateOf(track.album) }
    var albumArtist by remember(track.id) { mutableStateOf(track.albumArtist.orEmpty()) }
    var number by remember(track.id) { mutableStateOf(currentNumber) }
    var year by remember(track.id) { mutableStateOf(currentYear) }
    var genre by remember(track.id) { mutableStateOf(track.genre.orEmpty()) }

    // Only what changed is written, and a field emptied out is left alone rather than blanked: a song
    // with no title is never what anyone meant, and an emptied year is likelier a slip than a wish.
    fun changed(value: String, current: String): String? =
        value.trim().takeIf { it.isNotEmpty() && it != current }

    fun tags(): Tags = Tags(
        title = changed(title, track.title),
        artist = changed(artist, track.artist),
        album = changed(album, track.album),
        albumArtist = changed(albumArtist, track.albumArtist.orEmpty()),
        track = changed(number, currentNumber),
        year = changed(year, currentYear),
        genre = changed(genre, track.genre.orEmpty())
    )

    TagEditPage(
        title = stringResource(R.string.track_edit),
        uris = listOf(track.uri),
        tags = ::tags,
        onDone = onDone
    ) {
        TagField(stringResource(R.string.track_edit_title)) { MetroTextBox(title, { title = it }) }
        TagField(stringResource(R.string.track_edit_artist)) { MetroTextBox(artist, { artist = it }) }
        TagField(stringResource(R.string.album_edit_title)) { MetroTextBox(album, { album = it }) }
        TagField(stringResource(R.string.album_edit_album_artist)) {
            MetroTextBox(albumArtist, { albumArtist = it })
        }
        TagField(stringResource(R.string.track_edit_number)) { MetroTextBox(number, { number = it }) }
        TagField(stringResource(R.string.album_edit_year)) { MetroTextBox(year, { year = it }) }
        // Offered from the library for the same reason as on the album page: free text is how one
        // genre becomes two.
        TagField(stringResource(R.string.album_edit_genre)) {
            MetroSuggestBox(
                value = genre,
                onValueChange = { genre = it },
                suggestions = library.genres
            )
        }
    }
}
