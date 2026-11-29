package com.luna.music.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.luna.music.R
import com.luna.music.core.LocalServices
import com.luna.music.data.media.MetadataWriter
import com.luna.music.data.media.Tags
import com.metrocompose.MetroButton
import com.metrocompose.MetroPage
import com.metrocompose.MetroRegular
import com.metrocompose.MetroSemilight
import com.metrocompose.MetroTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The page every tag editor is: a column of fields, save and cancel, and the business of being
 * allowed to write the files at all.
 *
 * Shared by the album editor and the single-track editor, because everything below the fields is the
 * same for both — the write off the frame thread, the consent dialog Android raises for media the app
 * does not own and the retry once it comes back with a yes, and the button that settles that dialog
 * for good where the platform allows it. Only which files, and what to write into them, differ.
 *
 * [tags] is asked fresh on every attempt: what the user typed can change between the first try and
 * the retry that follows the consent dialog.
 */
@Composable
internal fun TagEditPage(
    title: String,
    uris: List<Uri>,
    tags: () -> Tags,
    onDone: () -> Unit,
    fields: @Composable ColumnScope.() -> Unit
) {
    val services = LocalServices.current
    val colors = MetroTheme.colors
    val writer = remember { MetadataWriter(services.appContext) }
    var failure by remember { mutableStateOf<String?>(null) }

    // Whether Android is still going to ask about every set of files separately. Re-read whenever
    // something that could change the answer comes back — the settings screen, or the runtime prompt.
    val context = LocalContext.current
    var asksEveryTime by remember { mutableStateOf(asksEveryTime(context)) }
    // On resume rather than through an activity result: that settings screen belongs to Settings'
    // own task, so `startActivityForResult` against it is answered CANCELLED the instant it is
    // launched and the screen never even comes forward. Coming back is the event that matters
    // anyway, and this way it is noticed however the user got there.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) asksEveryTime = asksEveryTime(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    fun openMediaManagement() {
        // Straight to this app's own row on that page. A device whose settings have no such screen
        // is left alone rather than crashed at.
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_REQUEST_MANAGE_MEDIA,
                    Uri.parse("package:" + context.packageName)
                )
            )
        }
    }
    // Media management is only half of it: the platform also wants the app to hold
    // ACCESS_MEDIA_LOCATION before it will skip the dialog — the reasoning being that an app allowed
    // to rewrite a file silently should already be able to see everything in it. Measured, because
    // it is the kind of requirement documentation states and platforms forget: with the special
    // access alone the dialog still came up, and with both it did not. Asked for here and nowhere
    // else, so nobody who never edits a tag is ever prompted for something that reads like location.
    val mediaLocation = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        asksEveryTime = asksEveryTime(context)
        // Refused, so the special access would buy nothing; the row stays, which is the truth.
        if (granted) openMediaManagement()
    }

    // Tagging is file I/O — a copy out, a rewrite and a copy back per file — so it runs off the frame
    // thread. The page says what it is doing while it happens; without that a twenty-track album
    // looks frozen.
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }

    fun finish(result: MetadataWriter.Result.Done) {
        // The library reads MediaStore, and the scanner has just been asked to re-read the files;
        // a rescan here picks up whatever it has already committed, and the content observer picks
        // up the rest.
        services.library.rescan()
        if (result.failures.isEmpty()) onDone() else failure = result.failures.joinToString("\n")
    }

    val consentRefused = stringResource(R.string.album_edit_no_consent)
    // The save and the consent dialog each need the other: the dialog's answer restarts the save, and
    // the save is what raises the dialog. One box holds the attempt so neither has to be declared
    // after the other.
    val attempts = remember { Attempts() }
    val consent = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) attempts.run(false)
    }

    // The retry after the dialog passes false, so a platform that still refuses is reported instead
    // of raising the dialog again for ever.
    attempts.run = { allowConsent ->
        failure = null
        val wanted = tags()
        if (wanted.isEmpty) {
            // Nothing was changed: there is nothing to write, and nothing to ask permission for.
            onDone()
        } else {
            saving = true
            scope.launch {
                val outcome = withContext(Dispatchers.IO) { writer.write(uris, wanted) }
                saving = false
                when (outcome) {
                    is MetadataWriter.Result.Done -> finish(outcome)
                    is MetadataWriter.Result.NeedsConsent ->
                        if (allowConsent) {
                            consent.launch(IntentSenderRequest.Builder(outcome.request).build())
                        } else {
                            failure = consentRefused
                        }
                    is MetadataWriter.Result.Failed -> failure = outcome.reason
                }
            }
        }
    }

    MetroPage(stringResource(R.string.overline_app), title) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
        ) {
            fields()

            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // Says what it is doing while it does it: rewriting tags is real file work, and a
                // button that just sits there reads as a dead button.
                MetroButton(
                    text = stringResource(
                        if (saving) R.string.album_edit_saving else R.string.action_save
                    ),
                    filled = true
                ) { if (!saving) attempts.run(true) }
                MetroButton(stringResource(R.string.action_cancel), onClick = onDone)
            }

            Spacer(Modifier.height(20.dp))
            Text(
                text = failure ?: stringResource(R.string.album_edit_explainer),
                color = if (failure != null) colors.accent else colors.subtle,
                fontFamily = MetroRegular,
                fontSize = 15.sp
            )

            // The consent dialog is per set of files, so editing ten albums means answering it ten
            // times. Since Android 12 that can be settled once, as a special app access the user
            // grants in system settings — which is where this goes, because it is the platform's
            // switch and not one of ours. Offered here rather than on a settings page: this is the
            // one screen where being asked again is the thing that just happened. It disappears once
            // granted, and it is not shown at all below Android 12, where there is nothing to offer.
            if (asksEveryTime) {
                Spacer(Modifier.height(16.dp))
                MetroButton(stringResource(R.string.album_edit_manage)) {
                    if (hasMediaLocation(context)) {
                        openMediaManagement()
                    } else {
                        mediaLocation.launch(Manifest.permission.ACCESS_MEDIA_LOCATION)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.album_edit_manage_explainer),
                    color = colors.subtle,
                    fontFamily = MetroRegular,
                    fontSize = 15.sp
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * Whether Android is still going to ask about every set of files, and there is something the user
 * can do.
 *
 * False below Android 12 as well — not because it does not ask there, but because there is no such
 * setting to send anyone to, and a button that leads nowhere is worse than the dialog it offers to
 * silence. Both halves have to be in place: the special access *and* [Manifest.permission.
 * ACCESS_MEDIA_LOCATION], or the dialog comes up regardless.
 */
private fun asksEveryTime(context: Context): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        !(MediaStore.canManageMedia(context) && hasMediaLocation(context))

private fun hasMediaLocation(context: Context): Boolean =
    context.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) ==
        PackageManager.PERMISSION_GRANTED

/** Holds the save attempt, so it and the consent dialog can each reach the other. */
private class Attempts {
    var run: (Boolean) -> Unit = {}
}

/** One labelled field of a tag editor. */
@Composable
internal fun TagField(label: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(bottom = 12.dp)) {
        Text(
            text = label,
            color = MetroTheme.colors.subtle,
            fontFamily = MetroSemilight,
            fontSize = 15.sp,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        content()
    }
}
