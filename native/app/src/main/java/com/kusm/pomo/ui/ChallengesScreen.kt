package com.kusm.pomo.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kusm.pomo.Engine
import com.kusm.pomo.R
import com.kusm.pomo.core.Challenge
import com.kusm.pomo.core.Tag
import com.kusm.pomo.data.AppData

private sealed interface Sheet {
    data object NewGroup : Sheet
    data class NewChallenge(val group: String) : Sheet
    data class Edit(val challenge: Challenge) : Sheet
    data class DeleteGroup(val group: String, val count: Int) : Sheet
    data class DeleteChallenge(val challenge: Challenge) : Sheet
}

@Composable
fun ChallengesScreen(data: AppData, engine: Engine, modifier: Modifier = Modifier) {
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    val close = { sheet = null }
    // Listed groups first, then any group that only exists on a challenge.
    val groups = (data.groups + data.challenges.map { it.group }).distinct()

    Column(modifier.padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.break_challenges), fontSize = 26.sp, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f),
            )
            Button(
                onClick = { sheet = Sheet.NewGroup },
                contentPadding = PaddingValues(start = 10.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
            ) {
                Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
                Text(stringResource(R.string.add_group), fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp))
            }
        }

        if (groups.isEmpty()) {
            Text(
                stringResource(R.string.no_groups_yet), color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(top = 60.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }

        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            groups.forEach { group ->
                val members = data.challenges.filter { it.group == group }
                item(key = "group:$group") {
                    Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            group.uppercase(), fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text("${members.size}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.outline)
                        FilledTonalButton(
                            onClick = { sheet = Sheet.NewChallenge(group) },
                            contentPadding = PaddingValues(start = 8.dp, end = 14.dp),
                            modifier = Modifier.padding(start = 10.dp),
                        ) {
                            Icon(Icons.Filled.Add, null, Modifier.size(16.dp))
                            Text(stringResource(R.string.add), fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 2.dp))
                        }
                        IconButton(onClick = { sheet = Sheet.DeleteGroup(group, members.size) }) {
                            Icon(Icons.Filled.Close, stringResource(R.string.delete), tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                if (members.isEmpty()) item(key = "empty:$group") {
                    Text(
                        stringResource(R.string.no_challenges_yet), fontSize = 13.sp, fontStyle = FontStyle.Italic,
                        color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                    )
                }
                items(members, key = { it.id }) { c ->
                    ChallengeRow(c, onClick = { sheet = Sheet.Edit(c) }, onDelete = { sheet = Sheet.DeleteChallenge(c) })
                }
            }
        }
    }

    when (val s = sheet) {
        null -> {}
        Sheet.NewGroup -> TextDialog(
            title = stringResource(R.string.new_group), placeholder = stringResource(R.string.group_name_placeholder),
            confirm = stringResource(R.string.create), onDismiss = close,
        ) { engine.addGroup(it); close() }

        is Sheet.NewChallenge -> TextDialog(
            title = stringResource(R.string.add_to_group, s.group), placeholder = stringResource(R.string.challenge_placeholder),
            confirm = stringResource(R.string.add), onDismiss = close,
        ) { engine.addChallenge(s.group, it); close() }

        is Sheet.Edit -> EditDialog(s.challenge, onDismiss = close) { text, tags ->
            engine.updateChallenge(s.challenge.id, text, tags); close()
        }

        is Sheet.DeleteGroup -> ConfirmDialog(
            title = stringResource(R.string.delete_group_title, s.group),
            text = if (s.count > 0) pluralStringResource(R.plurals.delete_group_desc, s.count, s.count) else stringResource(R.string.empty_group),
            confirm = stringResource(R.string.delete), onDismiss = close,
        ) { engine.deleteGroup(s.group); close() }

        is Sheet.DeleteChallenge -> ConfirmDialog(
            title = stringResource(R.string.delete_challenge_title), text = s.challenge.text,
            confirm = stringResource(R.string.delete), onDismiss = close,
        ) { engine.deleteChallenge(s.challenge.id); close() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChallengeRow(c: Challenge, onClick: () -> Unit, onDelete: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 6.dp, bottom = 6.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(c.text, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (c.tags.isNotEmpty()) {
                    FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        c.tags.forEach { tag ->
                            Text(
                                tag.label(), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clip(CircleShape).background(tag.color).padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Close, stringResource(R.string.delete), tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun TextDialog(title: String, placeholder: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it }, singleLine = true,
                placeholder = { Text(placeholder) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (text.isNotBlank()) onConfirm(text) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditDialog(challenge: Challenge, onDismiss: () -> Unit, onSave: (String, List<Tag>) -> Unit) {
    var text by remember { mutableStateOf(challenge.text) }
    var tags by remember { mutableStateOf(challenge.tags) }
    fun toggle(tag: Tag) {
        tags = when {
            tag in tags -> tags - tag
            // A challenge can be tied to one kind of break, not both.
            tag == Tag.LONG_BREAK_ONLY -> tags - Tag.SHORT_BREAK_ONLY + tag
            tag == Tag.SHORT_BREAK_ONLY -> tags - Tag.LONG_BREAK_ONLY + tag
            else -> tags + tag
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_challenge)) },
        text = {
            Column {
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(R.string.tags).uppercase(), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 18.dp, bottom = 4.dp),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tag.entries.forEach { tag ->
                        FilterChip(
                            selected = tag in tags, onClick = { toggle(tag) }, label = { Text(tag.label()) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = tag.color, selectedLabelColor = Color.White),
                            border = if (tag in tags) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text, tags) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onConfirm, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
