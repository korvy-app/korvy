package app.korvy.launcher.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.korvy.launcher.R
import app.korvy.launcher.platform.Review

/**
 * Shown once ever (see core/RatePrompt): a short, honest note from the maker. Google's rules: no "do you like it?"
 * first and no hint about stars, so the button just opens Korvy's Play page, where people rate however they like.
 */
@Composable
fun RateNote(vm: LauncherViewModel) {
    val show by vm.rateNote.collectAsStateWithLifecycle()
    val web = Review.webLink
    if (!show || web == null) return
    val context = LocalContext.current
    fun open(url: String) = runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    AlertDialog(
        onDismissRequest = { vm.rateNote.value = false },
        title = { Text(stringResource(R.string.rate_note_title)) },
        text = { Text(stringResource(R.string.rate_note_body)) },
        confirmButton = {
            TextButton(onClick = {
                vm.rateNote.value = false
                if (open(Review.storeLink ?: web).isFailure) open(web)
            }, modifier = Modifier.testTag("rate_note_rate")) { Text(stringResource(R.string.rate_note_rate)) }
        },
        dismissButton = {
            TextButton(onClick = { vm.rateNote.value = false }, modifier = Modifier.testTag("rate_note_later")) {
                Text(stringResource(R.string.rate_note_later))
            }
        },
        modifier = Modifier.testTag("rate_note"),
    )
}
