package com.sudiplun.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarOutline
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sudiplun.notes.core.ItemType
import com.sudiplun.notes.core.model.Item
import com.sudiplun.notes.core.model.ReplyData
import com.sudiplun.notes.resources.Res
import com.sudiplun.notes.resources.addNoteHint
import com.sudiplun.notes.resources.attachTooltip
import com.sudiplun.notes.resources.cancelReplyTooltip
import com.sudiplun.notes.resources.contactAttachmentLabel
import com.sudiplun.notes.resources.createTaskHint
import com.sudiplun.notes.resources.filesAttachmentLabel
import com.sudiplun.notes.resources.imagesAttachmentLabel
import com.sudiplun.notes.resources.locationAttachmentLabel
import com.sudiplun.notes.resources.noteTypeAudio
import com.sudiplun.notes.theme.AppDimens
import org.jetbrains.compose.resources.stringResource

@Composable
fun GroupItemsBottomBar(
    text: String,
    isTaskMode: Boolean,
    replyingTo: ReplyData? = null,
    onCancelReply: () -> Unit = {},
    onTextChange: (String) -> Unit,
    onSend: () -> Unit,
    onAttachClick: () -> Unit,
    onMicClick: () -> Unit,
) {
    val isTyping = text.trim().isNotEmpty()
    Column(modifier = Modifier.fillMaxWidth()) {
        if (replyingTo != null) {
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(
                            start = AppDimens.BottomInputBarPadding,
                            end = AppDimens.BottomInputBarPadding,
                            top = 6.dp,
                        )
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .height(IntrinsicSize.Min)
                        .padding(start = 8.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier =
                        Modifier.width(3.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.primary)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = replyingTo.text.ifBlank { "..." },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onCancelReply, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(Res.string.cancelReplyTooltip),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(AppDimens.BottomInputBarPadding)
                    .heightIn(min = AppDimens.BottomInputMinHeight),
            verticalAlignment = Alignment.Bottom,
        ) {
            Row(
                modifier =
                    Modifier.weight(1f)
                        .border(
                            width = AppDimens.BottomInputBorderWidth,
                            color = MaterialTheme.colorScheme.outlineVariant,
                            shape = RoundedCornerShape(AppDimens.BottomInputRadius),
                        )
                        .clip(RoundedCornerShape(AppDimens.BottomInputRadius))
                        .padding(
                            start = AppDimens.BottomInputPaddingHorizontal,
                            end = AppDimens.BottomActionOuterPadding,
                            top = AppDimens.BottomInputPaddingVertical,
                            bottom = AppDimens.BottomInputPaddingVertical,
                        ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (text.isEmpty()) {
                        Text(
                            text =
                                stringResource(
                                    if (isTaskMode) Res.string.createTaskHint
                                    else Res.string.addNoteHint
                                ),
                            color = MaterialTheme.colorScheme.outlineVariant,
                            fontWeight = FontWeight.Normal,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    BasicTextField(
                        value = text,
                        onValueChange = onTextChange,
                        maxLines = 10,
                        textStyle =
                            MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions =
                            KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Send,
                            ),
                        keyboardActions = KeyboardActions(onSend = { if (isTyping) onSend() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (!isTyping) {
                    IconButton(
                        onClick = onAttachClick,
                        modifier =
                            Modifier.size(
                                AppDimens.BottomActionButtonSize -
                                    AppDimens.BottomInputPaddingVertical
                            ),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = stringResource(Res.string.attachTooltip),
                            tint = MaterialTheme.colorScheme.outline,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(AppDimens.BottomActionOuterPadding))
            Box(
                modifier =
                    Modifier.padding(AppDimens.BottomActionOuterPadding)
                        .size(AppDimens.BottomActionButtonSize)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .clickable { if (isTyping) onSend() else onMicClick() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector =
                        when {
                            isTyping && isTaskMode -> Icons.Filled.Check
                            isTyping -> Icons.AutoMirrored.Filled.Send
                            else -> Icons.Filled.Mic
                        },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupAttachmentsSheet(
    onDismiss: () -> Unit,
    onAudio: () -> Unit,
    onImages: () -> Unit,
    onFiles: () -> Unit,
    onLocation: () -> Unit,
    onContact: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(bottom = AppDimens.EmptyStateInnerPadding)
        ) {
            ListItem(
                leadingContent = { Icon(Icons.Filled.Mic, null) },
                headlineContent = { Text(stringResource(Res.string.noteTypeAudio)) },
                modifier =
                    Modifier.clickable {
                        onDismiss()
                        onAudio()
                    },
            )
            ListItem(
                leadingContent = { Icon(Icons.Filled.Image, null) },
                headlineContent = { Text(stringResource(Res.string.imagesAttachmentLabel)) },
                modifier =
                    Modifier.clickable {
                        onDismiss()
                        onImages()
                    },
            )
            ListItem(
                leadingContent = { Icon(Icons.Filled.Folder, null) },
                headlineContent = { Text(stringResource(Res.string.filesAttachmentLabel)) },
                modifier =
                    Modifier.clickable {
                        onDismiss()
                        onFiles()
                    },
            )
            ListItem(
                leadingContent = { Icon(Icons.Filled.LocationOn, null) },
                headlineContent = { Text(stringResource(Res.string.locationAttachmentLabel)) },
                modifier =
                    Modifier.clickable {
                        onDismiss()
                        onLocation()
                    },
            )
            ListItem(
                leadingContent = { Icon(Icons.Filled.Contacts, null) },
                headlineContent = { Text(stringResource(Res.string.contactAttachmentLabel)) },
                modifier =
                    Modifier.clickable {
                        onDismiss()
                        onContact()
                    },
            )
        }
    }
}

@Composable
fun GroupSelectionBar(
    selectedItems: List<Item>,
    onClear: () -> Unit,
    onReply: (() -> Unit)? = null,
    onCopy: () -> Unit,
    onToggleTaskType: () -> Unit,
    onShare: () -> Unit,
    onEdit: () -> Unit,
    onToggleStar: () -> Unit,
    onDelete: () -> Unit,
    onTogglePin: () -> Unit,
) {
    val allStarred = selectedItems.isNotEmpty() && selectedItems.all { it.starred == 1 }
    val allPinned = selectedItems.isNotEmpty() && selectedItems.all { it.pinned == 1 }
    val onlyTaskItems =
        selectedItems.isNotEmpty() &&
            selectedItems.all { it.type == ItemType.TASK || it.type == ItemType.COMPLETED_TASK }
    val onlyTextOrTaskItems =
        selectedItems.isNotEmpty() &&
            selectedItems.all {
                it.type == ItemType.TEXT ||
                    it.type == ItemType.TASK ||
                    it.type == ItemType.COMPLETED_TASK
            }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).heightIn(min = 55.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClear) {
            Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(20.dp))
        }
        if (onReply != null && selectedItems.size == 1) {
            IconButton(onClick = onReply) {
                Icon(
                    Icons.AutoMirrored.Filled.Reply,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        if (onlyTextOrTaskItems) {
            IconButton(onClick = onCopy) {
                Icon(
                    Icons.Filled.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(onClick = onToggleTaskType) {
                Icon(
                    imageVector =
                        if (onlyTaskItems) Icons.Filled.TextFields else Icons.Filled.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        IconButton(onClick = onShare) {
            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(20.dp))
        }
        if (onlyTextOrTaskItems && selectedItems.size == 1) {
            IconButton(onClick = onEdit) {
                Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(20.dp))
            }
        }
        IconButton(onClick = onToggleStar) {
            Icon(
                imageVector = if (allStarred) Icons.Filled.StarOutline else Icons.Filled.Star,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(20.dp))
        }
        IconButton(onClick = onTogglePin) {
            Icon(
                imageVector = Icons.Filled.PushPin,
                contentDescription = null,
                tint =
                    if (allPinned) MaterialTheme.colorScheme.inversePrimary
                    else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
