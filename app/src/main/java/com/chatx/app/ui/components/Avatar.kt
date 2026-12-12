package com.chatx.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest

/**
 * A round profile picture. While there is no picture (none set, still loading, or offline) it
 * shows the first letter of [name] on a colored circle.
 *
 * [cacheKey] should be the picture's storage path: the temporary link in [imageUrl] changes every
 * hour, the picture does not, so the picture is downloaded only once.
 */
@Composable
fun Avatar(
    name: String,
    imageUrl: String?,
    cacheKey: String?,
    size: Dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = name.trimStart('@').take(1).uppercase(),
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            fontSize = (size.value * 0.42f).sp
        )
        if (imageUrl != null) {
            val context = LocalContext.current
            val request = remember(imageUrl, cacheKey) {
                ImageRequest.Builder(context)
                    .data(imageUrl)
                    .crossfade(300)
                    .apply {
                        if (cacheKey != null) {
                            memoryCacheKey(cacheKey)
                            diskCacheKey(cacheKey)
                        }
                    }
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = "Profile picture of $name",
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size)
            )
        }
    }
}
