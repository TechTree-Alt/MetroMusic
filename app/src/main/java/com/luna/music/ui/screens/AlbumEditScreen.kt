package com.luna.music.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.metrocompose.MetroEmptyNote
import com.metrocompose.MetroPage
import com.luna.music.ui.components.MetroSuggestBox
import com.luna.music.ui.components.MetroTextBox
import com.luna.music.R
import com.luna.music.core.LocalServices
import com.luna.music.data.media.MetadataWriter
import com.luna.music.data.media.Tags

/**
 * Editing what the library says about an album — by writing the tags inside its files.
 *
 * It wrote MediaStore's own columns until it turned out that Android simply ignores those writes for
 * metadata (see [MetadataWriter]), which is why saving used to do nothing at all. Tags are the real
 * thing: every app reads them, and a rescan now confirms an edit instead of undoing it.
 *
 * The saving, and the permission Android wants first, are [TagEditPage]'s; this page decides only
 * which fields an album has and what each of them writes.
 */
@Composable
fun AlbumEditScreen(albumId: Long, onDone: () -> Unit) {
    val services = LocalServices.current
    val library by services.library.library.collectAsStateWithLifecycle()
    val album = library.album(albumId)

    if (album == null) {
        MetroPage(stringResource(R.string.overline_app), stringResource(R.string.album_title)) {
            MetroEmptyNote(stringResource(R.string.album_gone))
        }
        return
    }

    val tracks = remember(library, albumId) { library.tracksOf(album) }

    // Two fields, because they are two different things: the album artist says whose record it is,
    // the artist says who plays each track. One field written into both is what turned every track of
    // a compilation into a track by "Various Artists". The artist is only offered as one value when
    // every track already agrees on it — on a compilation it starts empty, and empty leaves each
    // track's own credit alone.
    val sharedArtist = remember(tracks) {
        tracks.firstOrNull()?.artist?.takeIf { first -> tracks.all { it.artist == first } }
    }
    val currentAlbumArtist = remember(tracks) {
        tracks.mapNotNull { it.albumArtist?.takeIf(String::isNotBlank) }
            .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
    }
    val currentGenre = remember(tracks) { tracks.firstNotNullOfOrNull { it.genre } }
    var title by remember(album.id) { mutableStateOf(album.title) }
    var artist by remember(album.id) { mutableStateOf(sharedArtist.orEmpty()) }
    var albumArtist by remember(album.id) { mutableStateOf(currentAlbumArtist.orEmpty()) }
    var year by remember(album.id) {
        mutableStateOf(album.year.takeIf { it > 0 }?.toString().orEmpty())
    }
    var genre by remember(album.id) { mutableStateOf(currentGenre.orEmpty()) }

    // Only the fields that differ are sent — an untouched field should not be rewritten into the
    // file, and a blank year should not blank the tag.
    fun tags(): Tags = Tags(
        album = title.trim().takeIf { it != album.title },
        artist = artist.trim().takeIf { it.isNotEmpty() && it != sharedArtist },
        albumArtist = albumArtist.trim().takeIf { it.isNotEmpty() && it != currentAlbumArtist },
        year = year.trim().takeIf { it.isNotEmpty() && it != album.year.toString() },
        genre = genre.trim().takeIf { it.isNotEmpty() && it != currentGenre }
    )

    TagEditPage(
        title = stringResource(R.string.album_edit),
        uris = tracks.map { it.uri },
        tags = ::tags,
        onDone = onDone
    ) {
        TagField(stringResource(R.string.album_edit_title)) { MetroTextBox(title, { title = it }) }
        TagField(stringResource(R.string.album_edit_album_artist)) {
            MetroTextBox(albumArtist, { albumArtist = it })
        }
        TagField(stringResource(R.string.album_edit_artist)) {
            MetroTextBox(
                value = artist,
                onValueChange = { artist = it },
                placeholder = if (sharedArtist == null) {
                    stringResource(R.string.album_edit_artist_mixed)
                } else {
                    ""
                }
            )
        }
        TagField(stringResource(R.string.album_edit_year)) { MetroTextBox(year, { year = it }) }
        // The genre the library already knows about, offered as you type. Genres are free text in
        // every tagger there is, and this is the field where that costs something: "Electro" typed
        // again as "electro" is a second section in the panorama for the same music. The app folds
        // those together after the fact (settings → library → fix genre doubling); offering what
        // the other tracks say stops them being written in the first place.
        TagField(stringResource(R.string.album_edit_genre)) {
            MetroSuggestBox(
                value = genre,
                onValueChange = { genre = it },
                suggestions = library.genres
            )
        }
    }
}
