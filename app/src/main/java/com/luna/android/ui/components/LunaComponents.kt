package com.luna.android.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Settings
import com.luna.android.ui.theme.LunaIcons
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luna.android.R
import com.luna.android.storage.PhotoDownloadFormat
import com.luna.android.ui.model.DownloadStatus
import com.luna.android.ui.model.LunaTab
import com.luna.android.ui.theme.LunaShapes
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography

@Composable
fun LunaCard(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = LunaShapes.Card,
    backgroundColor: Color = LunaTheme.colors.card,
    borderColor: Color = LunaTheme.colors.line,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.then(
            if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier
        ),
        shape = shape,
        color = backgroundColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun LunaEmptyState(
    text: String,
    ctaLabel: String,
    onCta: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    LunaCard(modifier = modifier.fillMaxWidth(), contentPadding = PaddingValues(20.dp)) {
        Text(text = text, style = LunaTypography.Body, color = colors.muted)
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(LunaShapes.Inner)
                .background(colors.accent)
                .clickable(role = Role.Button, onClick = onCta)
                .padding(horizontal = 14.dp, vertical = 7.dp),
        ) {
            Text(text = ctaLabel, style = LunaTypography.Chip, color = colors.onAccent)
        }
    }
}

@Composable
fun LunaProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 5.dp,
    startColor: Color = LunaTheme.colors.accent2,
    endColor: Color = LunaTheme.colors.accent,
) {
    val clamped = progress.coerceIn(0f, 1f)
    // Drawn, not laid out: a progress tick only redraws this box.
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(LunaTheme.colors.tile)
            .drawBehind {
                val w = size.width * clamped
                if (w <= 0f) return@drawBehind
                if (startColor == endColor) {
                    drawRect(endColor, size = Size(w, size.height))
                } else {
                    drawRect(
                        Brush.horizontalGradient(listOf(startColor, endColor), endX = w),
                        size = Size(w, size.height),
                    )
                }
            },
    )
}

@Composable
fun LunaStatusPill(
    status: DownloadStatus,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    val (label, fg, bg) = when (status) {
        DownloadStatus.DOWNLOADING -> Triple(stringResource(R.string.status_downloading), colors.accent, colors.accentSoft)
        DownloadStatus.QUEUED -> Triple(stringResource(R.string.status_queued), colors.muted, colors.tile)
        DownloadStatus.PAUSED -> Triple(stringResource(R.string.status_paused), colors.warn, colors.warnBg)
        DownloadStatus.COMPLETED -> Triple(stringResource(R.string.status_done), colors.ok, colors.okBg)
        DownloadStatus.FAILED -> Triple(stringResource(R.string.status_failed), colors.err, colors.errBg)
    }
    Box(
        modifier = modifier
            .clip(LunaShapes.Chip)
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(
            text = label,
            style = LunaTypography.Chip,
            color = fg,
        )
    }
}

/** Segmented Grid / List view toggle shared by Downloads and Library screens. */
@Composable
fun ViewModeToggle(
    isGrid: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(26.dp))
            .background(Color(0x14FFFFFF))
            .border(1.dp, colors.line, RoundedCornerShape(26.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val gridLabel = stringResource(R.string.view_grid)
        val listLabel = stringResource(R.string.view_list)
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(if (isGrid) colors.accent else Color.Transparent)
                .clickable(role = Role.Tab) { onChange(true) }
                .semantics { contentDescription = gridLabel },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(16.dp)) {
                val c = if (isGrid) colors.onAccent else colors.text
                val s = size.width * 0.4f
                val gap = size.width * 0.2f
                drawRoundRect(c, Offset(0f, 0f), Size(s, s), CornerRadius(3f, 3f))
                drawRoundRect(c, Offset(s + gap, 0f), Size(s, s), CornerRadius(3f, 3f))
                drawRoundRect(c, Offset(0f, s + gap), Size(s, s), CornerRadius(3f, 3f))
                drawRoundRect(c, Offset(s + gap, s + gap), Size(s, s), CornerRadius(3f, 3f))
            }
        }
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(if (!isGrid) colors.accent else Color.Transparent)
                .clickable(role = Role.Tab) { onChange(false) }
                .semantics { contentDescription = listLabel },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Menu,
                contentDescription = null,
                tint = if (!isGrid) colors.onAccent else colors.text,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** Shared bottom multi-select bar for Downloads and Library screens. */
@Composable
fun SelectionActionBar(
    selectedCount: Int,
    allSelected: Boolean,
    onExit: () -> Unit,
    onToggleSelectAll: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = colors.island,
        border = BorderStroke(1.dp, colors.accent),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f, fill = false),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(colors.tile)
                        .clickable(role = Role.Button, onClick = onExit),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.action_close),
                        tint = colors.text,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.selected_count, selectedCount),
                    style = LunaTypography.CardTitle.copy(fontSize = 13.sp),
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = onToggleSelectAll,
                    shape = LunaShapes.Control,
                    border = BorderStroke(1.dp, colors.line),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(min = 40.dp),
                ) {
                    Text(
                        text = stringResource(if (allSelected) R.string.action_none else R.string.action_all),
                        color = colors.text,
                        fontSize = 13.sp,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                OutlinedButton(
                    onClick = onShare,
                    enabled = selectedCount > 0,
                    shape = LunaShapes.Control,
                    border = BorderStroke(1.dp, colors.line),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(min = 40.dp),
                ) {
                    Text(
                        text = stringResource(R.string.action_share),
                        color = colors.text,
                        fontSize = 13.sp,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                Button(
                    onClick = onDelete,
                    enabled = selectedCount > 0,
                    shape = LunaShapes.Control,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.errBg,
                        contentColor = colors.err,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(min = 40.dp),
                ) {
                    Text(
                        text = stringResource(R.string.action_delete),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/** Charcoal ambient background with subtle olive, emerald, and indigo radial light. */
@Composable
fun LunaAmbientBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LunaTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.panel)
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x556E7E40), Color.Transparent),
                        center = Offset(size.width * 0.55f, size.height * 0.04f),
                        radius = size.width * 0.72f,
                    ),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x55224F38), Color.Transparent),
                        center = Offset(size.width * 0.06f, size.height * 0.92f),
                        radius = size.width * 0.75f,
                    ),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x55343666), Color.Transparent),
                        center = Offset(size.width * 0.98f, size.height * 0.58f),
                        radius = size.width * 0.78f,
                    ),
                )
            },
        content = content,
    )
}

/** Floating circular glass pill dock at the bottom, plus the system navigation-bar inset. */
@Composable
fun LunaBottomNav(
    selectedTab: LunaTab,
    activeCount: Int,
    onSelectTab: (LunaTab) -> Unit,
    showMusicTab: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(32.dp))
                .background(Color(0x18FFFFFF))
                .border(1.dp, colors.line, RoundedCornerShape(32.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NavTabItem(
                label = stringResource(R.string.nav_downloads),
                icon = Icons.Rounded.Home,
                selected = selectedTab == LunaTab.DOWNLOADS,
                badgeCount = activeCount,
                onClick = { onSelectTab(LunaTab.DOWNLOADS) },
            )
            if (showMusicTab) {
                NavTabItem(
                    label = stringResource(R.string.nav_music),
                    icon = LunaIcons.MusicNote,
                    selected = selectedTab == LunaTab.MUSIC,
                    badgeCount = 0,
                    onClick = { onSelectTab(LunaTab.MUSIC) },
                )
            }
            NavTabItem(
                label = stringResource(R.string.nav_browser),
                icon = LunaIcons.Language,
                selected = selectedTab == LunaTab.BROWSER,
                badgeCount = 0,
                onClick = { onSelectTab(LunaTab.BROWSER) },
            )
            NavTabItem(
                label = stringResource(R.string.nav_library),
                icon = LunaIcons.Folder,
                selected = selectedTab == LunaTab.LIBRARY,
                badgeCount = 0,
                onClick = { onSelectTab(LunaTab.LIBRARY) },
            )
            NavTabItem(
                label = stringResource(R.string.nav_settings),
                icon = Icons.Rounded.Settings,
                selected = selectedTab == LunaTab.SETTINGS,
                badgeCount = 0,
                onClick = { onSelectTab(LunaTab.SETTINGS) },
            )
        }
    }
}

@Composable
private fun NavTabItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    badgeCount: Int,
    onClick: () -> Unit,
) {
    val colors = LunaTheme.colors
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(if (selected) colors.accent else Color.Transparent)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) colors.onAccent else colors.text,
            modifier = Modifier.size(22.dp),
        )
        if (badgeCount > 0 && !selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 4.dp)
                    .clip(CircleShape)
                    .background(colors.accent)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text(
                    text = badgeCount.toString(),
                    style = LunaTypography.Chip.copy(fontSize = 11.sp, lineHeight = 13.sp),
                    color = colors.onAccent,
                )
            }
        }
    }
}

@Composable
fun AddUrlDialog(
    photoFormat: PhotoDownloadFormat = PhotoDownloadFormat.ORIGINAL,
    onSelectPhotoFormat: (PhotoDownloadFormat) -> Unit = {},
    onDismiss: () -> Unit,
    onAddUrl: (String) -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val colors = LunaTheme.colors
    val clipboard = LocalClipboardManager.current
    var urlText by remember {
        val initial = com.luna.android.extractor.UrlExtractor
            .extractFirstHttpUrl(clipboard.getText()?.text)
            .orEmpty()
        mutableStateOf(initial)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xA607090C))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .imePadding(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
            color = colors.panel,
            border = BorderStroke(1.dp, colors.line),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color(0x44FFFFFF))
                        .align(Alignment.CenterHorizontally),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.action_add_link),
                        style = LunaTypography.PageTitle.copy(fontSize = 20.sp),
                        color = colors.text,
                    )
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(colors.tile)
                            .clickable(role = Role.Button, onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_close),
                            tint = colors.text,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.add_link_hint),
                    style = LunaTypography.Body,
                    color = colors.muted,
                )
                OutlinedTextField(
                    value = urlText,
                    onValueChange = { urlText = it },
                    placeholder = { Text("https://...", color = colors.faint) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (urlText.isNotBlank()) {
                                onAddUrl(urlText)
                                onDismiss()
                            }
                        },
                    ),
                    shape = LunaShapes.Tile,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.line,
                        focusedTextColor = colors.text,
                        unfocusedTextColor = colors.text,
                        focusedContainerColor = colors.card,
                        unfocusedContainerColor = colors.card,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(text = stringResource(R.string.label_photo_colon), style = LunaTypography.Meta, color = colors.muted)
                        PhotoDownloadFormat.entries.forEach { format ->
                            val selected = photoFormat == format
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 36.dp)
                                    .clip(LunaShapes.Chip)
                                    .background(if (selected) colors.accent else colors.tile)
                                    .then(if (!selected) Modifier.border(1.dp, colors.line, LunaShapes.Chip) else Modifier)
                                    .clickable { onSelectPhotoFormat(format) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = format.label,
                                    style = LunaTypography.Chip,
                                    color = if (selected) colors.onAccent else colors.text,
                                )
                            }
                        }
                    }
                    Text(text = stringResource(R.string.label_video_mp4), style = LunaTypography.Meta, color = colors.muted)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            val pasted = clipboard.getText()?.text.orEmpty()
                            if (pasted.isNotBlank()) urlText = pasted.trim()
                        },
                        shape = LunaShapes.Control,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Icon(
                            imageVector = LunaIcons.ContentPaste,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_paste), color = colors.text)
                    }
                    Button(
                        onClick = {
                            if (urlText.isNotBlank()) {
                                onAddUrl(urlText)
                                onDismiss()
                            }
                        },
                        enabled = urlText.isNotBlank(),
                        shape = LunaShapes.Control,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.onAccent,
                        ),
                        modifier = Modifier.weight(1.3f).heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_add_to_queue), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
