package com.ianmusica.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ianmusica.android.theme.IanMusicTheme
import com.ianmusica.android.theme.IanMusicTypography
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens

@Composable
fun SideMenuDrawer(
    onNavigateToSettings: () -> Unit,
    onSleepTimerClick: () -> Unit,
    onClose: () -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier
) {
    val isLightTheme = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val containerColor = if (isLightTheme) Color.White.copy(0.75f) else Color.Black.copy(0.5f)
    val contentColor = if (isLightTheme) Color.Black else Color.White

    // The drawer container
    Box(
        modifier = modifier
            .fillMaxHeight()
            .width(320.dp)
            .drawBackdrop(
                backdrop = backdrop,
                shape = { RoundedCornerShape(topEnd = 32.dp, bottomEnd = 32.dp) },
                effects = {
                    colorControls(
                        brightness = if (isLightTheme) 0.3f else -0.1f,
                        saturation = 1.3f
                    )
                    blur(if (isLightTheme) 32f.dp.toPx() else 48f.dp.toPx())
                    lens(24f.dp.toPx(), 48f.dp.toPx(), depthEffect = true)
                },
                onDrawSurface = { drawRect(containerColor) }
            )
            .border(
                0.5.dp, 
                Color.White.copy(if (isLightTheme) 0.5f else 0.1f), 
                RoundedCornerShape(topEnd = 32.dp, bottomEnd = 32.dp)
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 48.dp, bottom = 24.dp)
        ) {
            // Profile Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 12.dp)
                    .clickable(onClick = onClose), // Close for now
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Mock Avatar
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.Gray.copy(alpha = 0.3f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Person, contentDescription = null, tint = contentColor.copy(alpha = 0.7f))
                }
                
                Spacer(modifier = Modifier.width(16.dp))
                
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "一只路过的van",
                        style = IanMusicTypography.Headline,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "UID: 123456789",
                        style = IanMusicTypography.Caption1,
                        color = contentColor.copy(alpha = 0.6f)
                    )
                }
                
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = contentColor.copy(alpha = 0.5f)
                )
            }

            // VIP Banner Mock
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFFE9B3B8).copy(alpha = 0.2f))
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "限时！最高送108天SVIP",
                            style = IanMusicTypography.Body.copy(fontWeight = FontWeight.Bold),
                            color = Color(0xFFE9B3B8)
                        )
                        Text(
                            text = "续费立享20+项黑胶特权",
                            style = IanMusicTypography.Caption1,
                            color = contentColor.copy(alpha = 0.6f)
                        )
                    }
                    Button(
                        onClick = { /* TODO */ },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE9B3B8)),
                        shape = RoundedCornerShape(50)
                    ) {
                        Text("立即续费", color = Color.White, style = IanMusicTypography.Caption1.copy(fontWeight = FontWeight.Bold))
                    }
                }
            }

            HorizontalDivider(color = contentColor.copy(alpha = 0.1f), modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))

            // Menu Items
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                item { DrawerMenuItem(icon = Icons.Rounded.Email, title = "我的消息", badge = "81", contentColor = contentColor) }
                item { DrawerMenuItem(icon = Icons.Rounded.Cloud, title = "我的云贝", subtitle = "免费兑换黑胶VIP", contentColor = contentColor) }
                item { DrawerMenuItem(icon = Icons.Rounded.Checkroom, title = "装扮中心", subtitle = "一只小白熊来咯!", contentColor = contentColor) }
                item { DrawerMenuItem(icon = Icons.Rounded.Lightbulb, title = "创作者中心", contentColor = contentColor) }
                
                item { HorizontalDivider(color = contentColor.copy(alpha = 0.1f), modifier = Modifier.padding(horizontal = 12.dp, vertical = 16.dp)) }
                
                item { DrawerMenuItem(icon = Icons.Rounded.History, title = "最近播放", contentColor = contentColor) }
                item { DrawerMenuItem(icon = Icons.Rounded.Timer, title = "定时关闭", contentColor = contentColor, onClick = onSleepTimerClick) }
                item { DrawerMenuItem(icon = Icons.Rounded.Storefront, title = "商城", contentColor = contentColor) }
                item { DrawerMenuItem(icon = Icons.Rounded.ConfirmationNumber, title = "云村有票", contentColor = contentColor) }
                item { DrawerMenuItem(icon = Icons.Rounded.SupportAgent, title = "我的客服", contentColor = contentColor) }
            }

            // Bottom Actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 16.dp)
                    .navigationBarsPadding(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .clickable { 
                            onClose()
                            onNavigateToSettings() 
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Settings", modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("设置", color = MaterialTheme.colorScheme.onSurfaceVariant, style = IanMusicTypography.Body.copy(fontWeight = FontWeight.Bold))
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .clickable { onClose() },
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                        Icon(Icons.Rounded.GridView, contentDescription = "More", modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("更多", color = MaterialTheme.colorScheme.onSurfaceVariant, style = IanMusicTypography.Body.copy(fontWeight = FontWeight.Bold))
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerMenuItem(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    badge: String? = null,
    contentColor: Color,
    onClick: () -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = contentColor.copy(alpha = 0.8f),
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = title,
            style = IanMusicTypography.Body.copy(fontSize = 16.sp),
            color = contentColor
        )
        Spacer(modifier = Modifier.weight(1f))
        
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = IanMusicTypography.Caption1,
                color = contentColor.copy(alpha = 0.5f)
            )
        } else if (badge != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFFE9B3B8)) // Redish badge
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badge,
                    style = IanMusicTypography.Caption2.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )
            }
        }
    }
}
