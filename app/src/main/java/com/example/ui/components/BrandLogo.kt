package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.BrandBlue

/**
 * Matches Web AppShell's Blue-600 rounded Radio badge logo.
 */
@Composable
fun BrandLogo(
    size: Dp = 36.dp,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = size * 0.30f,
    showBorder: Boolean = false
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .size(size)
            .shadow(elevation = if (size >= 40.dp) 8.dp else 4.dp, shape = shape, ambientColor = BrandBlue, spotColor = BrandBlue)
            .clip(shape)
            .background(BrandBlue),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Outlined.Sensors,
            contentDescription = stringResource(id = R.string.cd_app_logo),
            tint = Color.White,
            modifier = Modifier.size(size * 0.54f)
        )
    }
}
