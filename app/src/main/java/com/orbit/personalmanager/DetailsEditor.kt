package com.orbit.personalmanager

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbit.personalmanager.data.Intention
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DetailsEditor(
    intention: Intention,
    intentions: List<Intention>,
    saving: Boolean,
    error: Boolean,
    onSave: (String, List<String>, List<Long>, LocalDate?) -> Unit,
    onDismiss: () -> Unit,
) {
    var description by rememberSaveable(intention.id) { mutableStateOf(intention.description) }
    var tags by rememberSaveable(intention.id) { mutableStateOf(intention.tags.toList()) }
    var tagInput by rememberSaveable(intention.id) { mutableStateOf("") }
    var relatedIds by rememberSaveable(intention.id) { mutableStateOf(intention.relatedIds.toLongArray()) }
    var deadline by rememberSaveable(intention.id) { mutableStateOf(intention.deadlineDate.orEmpty()) }
    val otherIntentions = remember(intentions, intention.id) { intentions.filter { it.id != intention.id } }
    val titleCounts = remember(intentions) { intentions.groupingBy { it.title }.eachCount() }
    val context = LocalContext.current
    val newTag = cleanTag(tagInput)?.takeIf { it !in tags }
    val addTag = {
        if (!saving && newTag != null) {
            tags = tags + newTag
            tagInput = ""
        }
    }
    val currentSaving by rememberUpdatedState(saving)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || !currentSaving },
    )

    ModalBottomSheet(
        onDismissRequest = { if (!saving) onDismiss() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        val focus = LocalFocusManager.current
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 16.dp)) {
            LazyColumn(
                Modifier.weight(1f, fill = false),
                contentPadding = PaddingValues(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "description") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            stringResource(R.string.intention_details_edit),
                            Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleLarge,
                        )
                        OrbitTextField(
                            value = description,
                            onValueChange = { description = it },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !saving,
                            label = stringResource(R.string.intention_details_description),
                            minLines = 3,
                            maxLines = 6,
                        )
                    }
                }
                item(key = "deadline") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        DeadlineField(Deadline.parse(deadline), !saving) { deadline = it?.toString().orEmpty() }
                    }
                }
                item(key = "tags") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OrbitTextField(
                                value = tagInput,
                                onValueChange = { tagInput = it },
                                modifier = Modifier.weight(1f),
                                enabled = !saving,
                                label = stringResource(R.string.intention_details_tags),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { addTag() }),
                            )
                            TextButton(onClick = addTag, enabled = !saving && newTag != null) {
                                Text(stringResource(R.string.intention_details_add_tag))
                            }
                        }
                        if (tags.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(tags, key = { it }) { tag ->
                                    val removeLabel = stringResource(R.string.intention_details_remove_tag, tag)
                                    AssistChip(
                                        onClick = { tags = tags - tag },
                                        label = { Text(tag, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        trailingIcon = { Text("×") },
                                        modifier = Modifier.widthIn(max = 248.dp)
                                            .semantics { contentDescription = removeLabel },
                                        enabled = !saving,
                                        shape = RoundedCornerShape(50),
                                        border = null,
                                        colors = AssistChipDefaults.assistChipColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                        ),
                                    )
                                }
                            }
                        }
                        // Tags made in Settings or used on other items, one tap to add (INT-05, still optional).
                        val suggestions = allTags(context, intentions).filter { it !in tags }
                        if (suggestions.isNotEmpty()) {
                            Text(stringResource(R.string.tags_suggest), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(suggestions, key = { "suggest-$it" }) { tag ->
                                    OrbitChip(false, { if (!saving) tags = tags + tag }, "#$tag")
                                }
                            }
                        }
                    }
                }
                item(key = "relations-heading") {
                    Text(
                        stringResource(R.string.intention_details_related),
                        Modifier.padding(top = 8.dp).semantics { heading() },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (otherIntentions.isEmpty()) {
                        Text(
                            stringResource(R.string.intention_details_no_relations),
                            Modifier.padding(top = 4.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                items(otherIntentions, key = { it.id }) { related ->
                    val checked = related.id in relatedIds
                    val duplicate = titleCounts.getValue(related.title) > 1
                    Row(
                        Modifier.fillMaxWidth()
                            .toggleable(value = checked, enabled = !saving, role = Role.Checkbox) { selected ->
                                relatedIds = if (selected) {
                                    relatedIds + related.id
                                } else {
                                    relatedIds.filterNot { it == related.id }.toLongArray()
                                }
                            }
                            .heightIn(min = 48.dp)
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = checked, onCheckedChange = null, enabled = !saving)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(related.title, style = MaterialTheme.typography.bodyLarge)
                            val status = statusLabel(related.status)
                            val summary = if (duplicate) {
                                "$status · ${stringResource(R.string.intentions_list_id, related.id)}"
                            } else status
                            Text(
                                summary,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            if (duplicate && related.description.isNotBlank()) {
                                Text(
                                    related.description,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
            HorizontalDivider()
            if (error) {
                Text(
                    stringResource(R.string.intention_details_save_failed),
                    Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(onClick = onDismiss, enabled = !saving) {
                    Text(stringResource(R.string.intention_cancel))
                }
                Button(
                    onClick = {
                        focus.clearFocus()
                        onSave(description, tags + listOfNotNull(newTag), relatedIds.toList(), Deadline.parse(deadline))
                    },
                    enabled = !saving,
                ) {
                    Text(stringResource(if (saving) R.string.intention_saving else R.string.intention_save_changes))
                }
            }
        }
    }
}
