package com.salama.tv.player

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.salama.tv.data.EpgEntry
import com.salama.tv.ui.components.ProgressBar
import com.salama.tv.ui.theme.Salama
import java.util.Date

data class OverlayInfo(
    val number: Int?,
    val title: String,
    val subtitle: String? = null,
    val image: String?,
    val isLive: Boolean,
    val now: EpgEntry? = null,
    val next: EpgEntry? = null,
)

@Composable
fun PlayerOverlay(info: OverlayInfo?, status: String?) {
    val context = LocalContext.current
    val timeFmt = remember { DateFormat.getTimeFormat(context) }
    val last = remember { arrayOfNulls<OverlayInfo>(1) }
    if (info != null) last[0] = info
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = info != null,
            enter = fadeIn() + slideInVertically { it / 3 },
            exit = fadeOut() + slideOutVertically { it / 3 },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            // Keep showing the last info while it animates out.
            val i = info ?: last[0] ?: return@AnimatedVisibility
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.9f))))
                    .padding(start = 48.dp, end = 48.dp, top = 60.dp, bottom = 36.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (i.image != null) {
                        Box(
                            Modifier.size(120.dp, 72.dp).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.08f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            AsyncImage(i.image, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(8.dp))
                        }
                        Spacer(Modifier.width(20.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (i.isLive) {
                                Text(
                                    "LIVE",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Salama.Live).padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                            i.number?.let { Text(it.toString(), color = Salama.TextMid, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }
                            Text(i.title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        i.subtitle?.let {
                            Spacer(Modifier.height(4.dp))
                            Text(it, style = MaterialTheme.typography.bodyMedium, color = Salama.TextMid)
                        }
                        i.now?.let { now ->
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Now: ${now.title}  ·  ${timeFmt.format(Date(now.startMs))} – ${timeFmt.format(Date(now.endMs))}",
                                color = Salama.TextHi, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(6.dp))
                            ProgressBar(now.progress(), Modifier.width(360.dp).clip(RoundedCornerShape(2.dp)), height = 3.dp)
                        }
                        i.next?.let { next ->
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Next: ${next.title}  ·  ${timeFmt.format(Date(next.startMs))}",
                                color = Salama.TextMid, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        if (status != null) {
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 36.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color.Black.copy(alpha = 0.75f))
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (status.startsWith("Reconnecting")) {
                    CircularProgressIndicator(color = Salama.AccentHi, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(10.dp))
                }
                Text(status, color = Color.White, fontSize = 14.sp)
            }
        }
    }
}
