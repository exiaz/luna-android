package com.luna.android.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luna.android.R
import com.luna.android.appearance.AppIcon
import com.luna.android.storage.SocialPlatform
import com.luna.android.ui.components.LunaCard
import com.luna.android.ui.theme.LunaIcons
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography

@Composable
fun AppearanceCard(
    currentIcon: AppIcon,
    customLogo: ImageBitmap?,
    needsRestart: Boolean,
    onSelectIcon: (AppIcon) -> Unit,
    onPickPhoto: () -> Unit,
    onRestart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    LunaCard(modifier = modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
        Text(text = stringResource(R.string.section_appearance), style = LunaTypography.CardTitle, color = colors.accent)
        Spacer(Modifier.height(10.dp))
        AppearanceContent(
            currentIcon = currentIcon,
            customLogo = customLogo,
            needsRestart = needsRestart,
            onSelectIcon = onSelectIcon,
            onPickPhoto = onPickPhoto,
            onRestart = onRestart,
        )
    }
}

@Composable
fun AppearanceContent(
    currentIcon: AppIcon,
    customLogo: ImageBitmap?,
    needsRestart: Boolean,
    onSelectIcon: (AppIcon) -> Unit,
    onPickPhoto: () -> Unit,
    onRestart: () -> Unit,
) {
    val colors = LunaTheme.colors
    // Live squircle launcher preview
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.radialGradient(
                            listOf(Color(0xFFC5D3BE), Color(0xFF7F93A3), Color(0xFF434665)),
                        ),
                    )
                    .border(1.dp, colors.line, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (customLogo != null) {
                    Image(
                        bitmap = customLogo,
                        contentDescription = "Launcher preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    val tint = when (currentIcon) {
                        AppIcon.LILAC -> Color(0xFFEADCFF)
                        AppIcon.MONO -> Color.White
                        AppIcon.GLOW -> Color(0xFFD2FF9B)
                    }
                    Icon(
                        imageVector = LunaIcons.DarkMode,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(text = "Launcher preview", style = LunaTypography.CardTitle, color = colors.text)
                Text(
                    text = if (customLogo != null) "Custom gallery photo" else "APK preset: ${currentIcon.label}",
                    style = LunaTypography.Meta.copy(fontSize = 12.sp),
                    color = colors.muted,
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AppIcon.entries.forEach { icon ->
                IconTile(
                    label = icon.label,
                    selected = currentIcon == icon && customLogo == null,
                    onClick = { onSelectIcon(icon) },
                    modifier = Modifier.weight(1f),
                ) { IconOrbSwatch(icon) }
            }
            IconTile(
                label = "Photo",
                selected = customLogo != null,
                onClick = onPickPhoto,
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .aspectRatio(1f)
                        .clip(CircleShape)
                        .background(colors.tile)
                        .border(1.dp, colors.line, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (customLogo != null) {
                        Image(
                            bitmap = customLogo,
                            contentDescription = "Your photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            imageVector = LunaIcons.Image,
                            contentDescription = null,
                            tint = colors.muted,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(
            text = "Tap Photo to pick or change your custom in-app logo and home-screen shortcut. App drawer icons use built-in APK presets.",
            style = LunaTypography.Meta.copy(fontSize = 12.sp),
            color = colors.muted,
        )

        if (needsRestart) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "Reopen app to refresh launcher.", style = LunaTypography.Meta.copy(fontSize = 12.sp), color = colors.muted)
                PillButton(text = "Apply & reopen", filled = true, onClick = onRestart)
            }
        }
}

@Composable
fun AccountsCard(
    signedIn: Set<SocialPlatform>,
    onSignIn: (SocialPlatform) -> Unit,
    onSignOut: (SocialPlatform) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    LunaCard(modifier = modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
        Text(text = stringResource(R.string.section_accounts), style = LunaTypography.CardTitle, color = colors.accent)
        Spacer(Modifier.height(6.dp))
        AccountsContent(
            signedIn = signedIn,
            onSignIn = onSignIn,
            onSignOut = onSignOut,
        )
    }
}

@Composable
fun AccountsContent(
    signedIn: Set<SocialPlatform>,
    onSignIn: (SocialPlatform) -> Unit,
    onSignOut: (SocialPlatform) -> Unit,
) {
    val colors = LunaTheme.colors
    for (platform in SocialPlatform.entries) {
        val isSignedIn = platform in signedIn
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(text = platform.label, style = LunaTypography.CardTitle, color = colors.text)
                Text(
                    text = if (isSignedIn) "Signed in" else "Not signed in",
                    style = LunaTypography.Meta.copy(fontSize = 12.sp),
                    color = if (isSignedIn) colors.ok else colors.muted,
                )
            }
            if (isSignedIn) {
                PillButton(text = "Sign out", filled = false, onClick = { onSignOut(platform) })
            } else {
                PillButton(text = "Sign in", filled = true, onClick = { onSignIn(platform) })
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    Text(
        text = "Optional. Only the session cookie is kept, encrypted on this device. Never your password.",
        style = LunaTypography.Meta.copy(fontSize = 12.sp),
        color = colors.muted,
    )
}

@Composable
private fun IconTile(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    swatch: @Composable () -> Unit,
) {
    val colors = LunaTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .heightIn(min = 90.dp)
            .clip(shape)
            .background(colors.tile)
            .then(if (selected) Modifier.border(2.dp, colors.accent, shape) else Modifier.border(1.dp, colors.line, shape))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Box(modifier = Modifier.size(40.dp).aspectRatio(1f), contentAlignment = Alignment.Center) { swatch() }
        Text(
            text = label,
            style = LunaTypography.Chip.copy(fontSize = 12.sp),
            color = if (selected) colors.accent else colors.text,
            maxLines = 1,
        )
    }
}

@Composable
private fun IconOrbSwatch(icon: AppIcon) {
    val colors = LunaTheme.colors
    val tint = when (icon) {
        AppIcon.LILAC -> Color(0xFFEADCFF)
        AppIcon.MONO -> Color.White
        AppIcon.GLOW -> Color(0xFFD2FF9B)
    }
    Box(
        modifier = Modifier
            .size(40.dp)
            .aspectRatio(1f)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    listOf(Color(0xFFC5D3BE), Color(0xFF7F93A3), Color(0xFF434665)),
                ),
            )
            .border(1.dp, colors.line, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = LunaIcons.DarkMode,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun PillButton(
    text: String,
    filled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(if (filled) colors.accent else colors.tile)
            .then(if (filled) Modifier else Modifier.border(1.dp, colors.line, CircleShape))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = LunaTypography.Chip.copy(fontSize = 13.sp),
            color = if (filled) colors.onAccent else colors.text,
        )
    }
}
