package mangaapp.extension

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import mangaapp.extension.ExtensionPackInstaller.State
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.LabeledCheckbox
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun ExtensionPackDialog(
    state: State,
    onInstall: (includeMixed: Boolean) -> Unit,
    onDismissRequest: () -> Unit,
) {
    var includeMixed by rememberSaveable { mutableStateOf(true) }
    val canRetry = state == State.Unavailable || (state is State.Finished && state.failed.isNotEmpty())

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(text = stringResource(MR.strings.ext_pack_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
            ) {
                when (state) {
                    State.Idle -> {
                        Text(text = stringResource(MR.strings.ext_pack_message, ExtensionPack.packages.size))
                        LabeledCheckbox(
                            label = stringResource(MR.strings.ext_pack_include_mixed),
                            checked = includeMixed,
                            onCheckedChange = { includeMixed = it },
                        )
                    }
                    State.Preparing -> {
                        Text(text = stringResource(MR.strings.ext_pack_preparing))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    is State.Installing -> {
                        Text(text = stringResource(MR.strings.ext_pack_progress, state.done, state.total))
                        LinearProgressIndicator(
                            progress = { if (state.total == 0) 1f else state.done.toFloat() / state.total },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    is State.Finished -> {
                        Text(
                            text = if (state.installed == 0 && state.failed.isEmpty()) {
                                stringResource(MR.strings.ext_pack_nothing_to_install)
                            } else {
                                stringResource(MR.strings.ext_pack_finished, state.installed)
                            },
                        )
                        if (state.failed.isNotEmpty()) {
                            Text(text = stringResource(MR.strings.ext_pack_failed, state.failed.joinToString()))
                        }
                    }
                    State.Unavailable -> Text(text = stringResource(MR.strings.ext_pack_unavailable))
                }
            }
        },
        confirmButton = {
            when {
                state == State.Idle -> TextButton(onClick = { onInstall(includeMixed) }) {
                    Text(text = stringResource(MR.strings.ext_install))
                }
                canRetry -> TextButton(onClick = { onInstall(includeMixed) }) {
                    Text(text = stringResource(MR.strings.action_retry))
                }
                else -> TextButton(onClick = onDismissRequest) {
                    Text(
                        text = stringResource(
                            if (state.isRunning) MR.strings.ext_pack_hide else MR.strings.action_ok,
                        ),
                    )
                }
            }
        },
        dismissButton = {
            if (state == State.Idle || canRetry) {
                TextButton(onClick = onDismissRequest) {
                    Text(text = stringResource(MR.strings.action_cancel))
                }
            }
        },
    )
}
