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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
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
        Text(text = "Appearance", style = LunaTypography.CardTitle, color = colors.accent)
        Spacer(Modifier.height(10.dp))
        Text(text = "App icon", style = LunaTypography.Body, color = colors.muted)
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AppIcon.entries.forEach { icon ->
                IconTile(
                    label = icon.label,
                    selected = currentIcon == icon,
                    onClick = { onSelectIcon(icon) },
                    modifier = Modifier.weight(1f),
                ) { IconSwatch(icon) }
            }
            IconTile(
                label = "Photo",
                selected = false,
                onClick = onPickPhoto,
                modifier = Modifier.weight(1f),
            ) {
                if (customLogo != null) {
                    Image(
                        bitmap = customLogo,
                        contentDescription = "Your photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(44.dp).clip(CircleShape),
                    )
                } else {
                    Icon(
                        imageVector = LunaIcons.Image,
                        contentDescription = null,
                        tint = colors.muted,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
        if (needsRestart) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "Restart app to apply.", style = LunaTypography.Meta, color = colors.muted)
                PillButton(text = "Restart", filled = true, onClick = onRestart)
            }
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
        Text(text = "Accounts", style = LunaTypography.CardTitle, color = colors.accent)
        Spacer(Modifier.height(6.dp))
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
                        style = LunaTypography.Meta,
                        color = colors.muted,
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
            style = LunaTypography.Meta,
            color = colors.muted,
        )
    }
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
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .heightIn(min = 96.dp)
            .clip(shape)
            .background(colors.tile)
            .then(if (selected) Modifier.border(2.dp, colors.accent, shape) else Modifier)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) { swatch() }
        Text(
            text = label,
            style = LunaTypography.Chip,
            color = if (selected) colors.accent else colors.muted,
            maxLines = 1,
        )
    }
}

@Composable
private fun IconSwatch(icon: AppIcon) {
    val colors = LunaTheme.colors
    val fill: Modifier = when (icon) {
        AppIcon.LILAC -> Modifier.background(colors.accent)
        AppIcon.MONO -> Modifier.background(colors.text)
        AppIcon.GLOW -> Modifier.background(
            Brush.radialGradient(listOf(colors.accent, colors.accent2, colors.panel)),
        )
    }
    Box(modifier = Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).then(fill))
}

@Composable
private fun PillButton(text: String, filled: Boolean, onClick: () -> Unit) {
    val colors = LunaTheme.colors
    Box(
        modifier = Modifier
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
            style = LunaTypography.Chip,
            color = if (filled) colors.onAccent else colors.text,
        )
    }
}
