package com.sudiplun.notes

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Workspaces
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sudiplun.notes.core.ItemType
import com.sudiplun.notes.core.model.Item
import com.sudiplun.notes.resources.Res
import com.sudiplun.notes.resources.emptyHomePageMessage
import com.sudiplun.notes.resources.noInternetMessage
import com.sudiplun.notes.resources.noteGroupCountPlural
import com.sudiplun.notes.resources.noteGroupCountSingle
import com.sudiplun.notes.resources.noteTypeAudio
import com.sudiplun.notes.resources.noteTypeContact
import com.sudiplun.notes.resources.noteTypeDocument
import com.sudiplun.notes.resources.noteTypeEmpty
import com.sudiplun.notes.resources.noteTypeImage
import com.sudiplun.notes.resources.noteTypeLocation
import com.sudiplun.notes.resources.noteTypeUnknown
import com.sudiplun.notes.resources.noteTypeVideo
import com.sudiplun.notes.resources.syncMenuItemLabel
import com.sudiplun.notes.sync.NotesStore
import com.sudiplun.notes.theme.AppColors
import com.sudiplun.notes.theme.AppDimens
import org.jetbrains.compose.resources.stringResource

@Composable
fun SyncPillButton(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(AppDimens.SyncPillRadius),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(end = AppDimens.SyncPillTrailingSpacing),
    ) {
        Text(
            text = stringResource(Res.string.syncMenuItemLabel),
            fontSize = AppDimens.SyncPillFontSize,
            color = MaterialTheme.colorScheme.primary,
            modifier =
                Modifier.padding(
                    horizontal = AppDimens.SyncPillPaddingHorizontal,
                    vertical = AppDimens.SyncPillPaddingVertical,
                ),
        )
    }
}

@Composable
fun OfflineStatusIndicator() {
    Surface(
        shape = RoundedCornerShape(AppDimens.SyncPillRadius),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.padding(end = AppDimens.SyncPillTrailingSpacing),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier.padding(
                    horizontal = AppDimens.SyncPillPaddingHorizontal,
                    vertical = AppDimens.SyncPillPaddingVertical,
                ),
        ) {
            Icon(
                imageVector = Icons.Filled.CloudOff,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = stringResource(Res.string.noInternetMessage),
                fontSize = AppDimens.SyncPillFontSize,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}

@Composable
fun SearchActionButton(contentDescription: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(imageVector = Icons.Filled.Search, contentDescription = contentDescription)
    }
}

@Composable
fun MoreOptionsActionButton(showPlanWarningDot: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Box {
            Icon(imageVector = Icons.Filled.MoreVert, contentDescription = null)
            if (showPlanWarningDot) {
                Box(
                    modifier =
                        Modifier.size(AppDimens.PlanBadgeSize)
                            .align(Alignment.TopEnd)
                            .background(AppColors.PlanBadgeRed, CircleShape)
                )
            }
        }
    }
}

@Composable
fun HomeCategoriesGroupsFab(reordering: Boolean, contentDescription: String, onClick: () -> Unit) {
    FloatingActionButton(onClick = onClick, shape = CircleShape) {
        Icon(
            imageVector = if (reordering) Icons.Filled.Check else Icons.Filled.Add,
            contentDescription = contentDescription,
        )
    }
}

@Composable
fun HomeCategoriesGroupsEmptyState() {
    Box(
        modifier = Modifier.fillMaxSize().padding(AppDimens.EmptyStateOuterPadding),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = stringResource(Res.string.emptyHomePageMessage),
            style =
                MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.primary),
            modifier = Modifier.padding(AppDimens.EmptyStateInnerPadding),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WidgetCategoryGroupRow(
    entry: NotesStore.HomeEntry,
    color: Color,
    showSummary: Boolean,
    showCategorySign: Boolean,
    selected: Boolean = false,
    onClick: () -> Unit = {},
    onLongClick: () -> Unit = {},
) {
    val isGroup = entry is NotesStore.HomeEntry.GroupEntry
    val subtitle =
        when (entry) {
            is NotesStore.HomeEntry.CategoryEntry -> {
                if (entry.groupCount == 1) {
                    stringResource(Res.string.noteGroupCountSingle, entry.groupCount)
                } else {
                    stringResource(Res.string.noteGroupCountPlural, entry.groupCount)
                }
            }
            is NotesStore.HomeEntry.GroupEntry -> notePreviewSummaryText(entry.lastItem)
        }

    Row(
        modifier =
            Modifier.fillMaxWidth()
                .background(
                    if (selected) {
                        MaterialTheme.colorScheme.surfaceContainer
                    } else {
                        Color.Transparent
                    }
                )
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(
                    start = AppDimens.ListTileContentStartPadding,
                    end = AppDimens.ListTileContentEndPadding,
                    top = AppDimens.ListTileMinVerticalPadding,
                    bottom = AppDimens.ListTileMinVerticalPadding,
                ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WidgetCategoryGroupAvatar(isGroup = isGroup, color = color)
        Spacer(modifier = Modifier.width(AppDimens.ListTileHorizontalTitleGap))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.SemiBold,
                fontSize = AppDimens.RowTitleFontSize,
                letterSpacing = AppDimens.RowTitleLetterSpacing,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (showSummary) {
                Text(
                    text = subtitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = AppDimens.RowSubtitleFontSize,
                    color = AppColors.SubtitleGrey,
                )
            }
        }
        if (!isGroup && showCategorySign) {
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outlineVariant,
            )
        }
    }
}

@Composable
fun WidgetCategoryGroupAvatar(isGroup: Boolean, color: Color) {
    val tinted = color.copy(alpha = AppDimens.AvatarColorAlpha)
    if (isGroup) {
        Box(modifier = Modifier.padding(AppDimens.GroupDotPadding)) {
            Box(modifier = Modifier.size(AppDimens.GroupDotSize).background(tinted, CircleShape))
        }
    } else {
        Box(modifier = Modifier.padding(AppDimens.CategoryIconPadding)) {
            Icon(imageVector = Icons.Filled.Workspaces, contentDescription = null, tint = tinted)
        }
    }
}

@Composable
private fun notePreviewSummaryText(item: Item?): String {
    if (item == null) return stringResource(Res.string.noteTypeEmpty)
    return when (item.type) {
        ItemType.TEXT,
        ItemType.TASK,
        ItemType.COMPLETED_TASK -> item.text
        ItemType.IMAGE -> stringResource(Res.string.noteTypeImage)
        ItemType.VIDEO -> stringResource(Res.string.noteTypeVideo)
        ItemType.AUDIO -> stringResource(Res.string.noteTypeAudio)
        ItemType.DOCUMENT -> stringResource(Res.string.noteTypeDocument)
        ItemType.CONTACT -> stringResource(Res.string.noteTypeContact)
        ItemType.LOCATION -> stringResource(Res.string.noteTypeLocation)
        else -> stringResource(Res.string.noteTypeUnknown)
    }
}
