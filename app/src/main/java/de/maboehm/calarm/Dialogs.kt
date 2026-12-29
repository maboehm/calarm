package de.maboehm.calarm

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
fun NumberDialog(
    title: String, value: Int, range: IntRange, onClose: () -> Unit, onReset: (() -> Unit)? = null, onSave: (Int) -> Unit,
) {
    // Opens with the old value selected, so typing replaces it.
    var text by remember { mutableStateOf(TextFieldValue("$value", TextRange(0, "$value".length))) }
    val number = text.text.toIntOrNull()?.takeIf { it in range }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                text, { text = it }, Modifier.focusRequester(autoFocus()), singleLine = true, isError = number == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                supportingText = { Text(stringResource(R.string.range, range.first, range.last)) },
            )
        },
        confirmButton = { TextButton({ onSave(number!!); onClose() }, enabled = number != null) { Text(stringResource(R.string.save)) } },
        dismissButton = {
            Row {
                if (onReset != null) TextButton({ onReset(); onClose() }) { Text(stringResource(R.string.use_default)) }
                TextButton(onClose) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

@Composable
fun LeadChoicesDialog(choices: List<Int>, onClose: () -> Unit, onChange: (List<Int>) -> Unit) {
    val res = LocalResources.current
    var adding by remember { mutableStateOf(false) }
    if (adding) return NumberDialog(stringResource(R.string.minutes_before), 15, 1..1440, { adding = false }) {
        onChange((choices + it).distinct())
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.lead_choices)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.lead_choices_detail))
                Spacer(Modifier.height(12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    choices.sortedDescending().forEach { m ->
                        InputChip(true, { onChange(choices - m) }, { Text(minutes(res, m)) }, trailingIcon = {
                            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.remove), Modifier.size(18.dp))
                        })
                    }
                    AssistChip({ adding = true }, { Text(stringResource(R.string.add)) }, leadingIcon = {
                        Icon(painterResource(R.drawable.ic_add), null, Modifier.size(18.dp))
                    })
                }
            }
        },
        confirmButton = { TextButton(onClose) { Text(stringResource(R.string.done)) } },
    )
}

@Composable
fun ChoiceDialog(title: String, options: List<String>, selected: Int, onClose: () -> Unit, onPick: (Int) -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options.forEachIndexed { i, name ->
                    Row(
                        Modifier.fillMaxWidth().selectable(i == selected, role = Role.RadioButton) { onClose(); onPick(i) }
                            .padding(vertical = 12.dp),
                        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
                    ) {
                        RadioButton(i == selected, null)
                        Text(name, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun TextDialog(title: String, onClose: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                text, { text = it }, Modifier.focusRequester(autoFocus()), singleLine = true,
                supportingText = { Text(stringResource(R.string.case_hint)) },
            )
        },
        confirmButton = {
            TextButton({ onSave(text.trim()); onClose() }, enabled = text.isNotBlank()) { Text(stringResource(R.string.add)) }
        },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Puts the cursor into a dialog's text field and opens the keyboard. */
@Composable
private fun autoFocus(): FocusRequester {
    val requester = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(100); requester.requestFocus() }
    return requester
}
