package com.leninasto.fnfmodinstaler

import android.util.Xml
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL

private data class Porter(val name: String, val handle: String, val channelId: String, val avatar: String, val vslice: Boolean)
private data class ChannelVideo(val id: String, val title: String)
private val porters = listOf(
    Porter("Asbelin", "LiterallyAsbelin", "UC5GgD67c-lSQIeHyc_9hDHQ", "https://yt3.googleusercontent.com/WfJZBZxCPx9IcXpwV6EouATMp8V9LKf3OIftWhsAMropS76Aq0IUP4PxIfrNF-nB7Br0QXJ5294=s176-c-k-c0x00ffffff-no-rj", false),
    Porter("Juann", "Juann123", "UC2H6SBrvy5ewIHtWOfPZjXQ", "https://yt3.googleusercontent.com/OBE1FpU2tAYKAukbaeLzx1CyCmaCwYwSS8lgy1VH4rhw5ZlMTqjetlH3jMzy9quH8MPVcM1zhw=s176-c-k-c0x00ffffff-no-rj", false),
    Porter("FNF BR", "FNF-BR", "UCtEMWRthfza-LaNz7H2Z3oQ", "https://yt3.googleusercontent.com/9BNA00xuig5tMPZc9RnCWmF4WS6njyr-umCzOeXjGyDZknNhK6ZUHBSjMOhweD078QdM1KUy=s176-c-k-c0x00ffffff-no-rj", false),
    Porter("HomuHomu833", "HomuHomu833", "UC2cw3Qm8r9Luxjxxk9BO0Wg", "https://yt3.googleusercontent.com/xIK7XPLILs-whkvPeei1j9jp-uYDaXXLVZWVf9a-JxuKlY9QktnkrtcpH8AdPwLa8gR6KXdmiw0=s176-c-k-c0x00ffffff-no-rj", false),
    Porter("Acedine", "Acedine", "UCSpXVpNST2X3VwDDGm6sWVQ", "https://yt3.googleusercontent.com/c8kEc4lM49dNeJJGvvfloeDrggeebyIpBWN4M-sJx2Ft1T-8zYtadPotQ86dzrHn0fAP4q3eDg=s176-c-k-c0x00ffffff-no-rj", true),
    Porter("CihuyAkzYT", "CihuyAkzYT", "UCJNRa0PHmWDhn9tqaPA55rw", "https://yt3.googleusercontent.com/cSPUUjxZXwKelWodsxbSrgpHQTph6vq6-S3fOxjzLPXHYLmqTnDvxxvky9Gh2nSpPeetUI0S=s176-c-k-c0x00ffffff-no-rj", true),
    Porter("Asier Porter", "asier-porter", "UC4Ae3QFEnEyKhOCRPdsWZiQ", "https://yt3.googleusercontent.com/paKP8oeJyRFszEiCjxDhDLI6Tmi357uc8Jw6tE1xZKCop9ghFCP20T7fbjP53jBxurAARpUkvw=s176-c-k-c0x00ffffff-no-rj", true)
)

private fun loadVideos(channelId: String): List<ChannelVideo> {
    val connection = URL("https://www.youtube.com/feeds/videos.xml?channel_id=$channelId").openConnection() as HttpURLConnection
    connection.connectTimeout = 8000
    connection.readTimeout = 8000
    try {
        if (connection.responseCode != 200) error("Feed unavailable")
        return connection.inputStream.buffered().use { input ->
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            parser.setInput(input, "UTF-8")
            val videos = mutableListOf<ChannelVideo>()
            var entry = false
            var id = ""
            var title = ""
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT && videos.size < 15) {
                if (event == XmlPullParser.START_TAG) {
                    when (parser.name) {
                        "entry" -> { entry = true; id = ""; title = "" }
                        "videoId" -> if (entry) id = parser.nextText()
                        "title" -> if (entry) title = parser.nextText()
                    }
                } else if (event == XmlPullParser.END_TAG && parser.name == "entry") {
                    if (id.matches(Regex("[A-Za-z0-9_-]{11}")) && title.isNotBlank()) videos.add(ChannelVideo(id, title))
                    entry = false
                }
                event = parser.next()
            }
            videos
        }
    } finally { connection.disconnect() }
}

@Composable
fun ExploreScreen(engine: AppDestinations) {
    val context = LocalContext.current
    val activity = context as MainActivity
    var vslice by remember(engine) { mutableStateOf(engine == AppDestinations.ORIGINAL) }
    var selected by remember { mutableStateOf<Porter?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    BackHandler(enabled = selected != null) { selected = null }
    val videos by produceState<Result<List<ChannelVideo>>?>(null, selected, attempt) {
        value = null
        selected?.let { porter -> value = withContext(Dispatchers.IO) { runCatching { loadVideos(porter.channelId) } } }
    }
    Column(Modifier.fillMaxSize()) {
        if (selected == null && (activity.donations.purchaseStatusKnown || (BuildConfig.DEBUG && BuildConfig.APPLICATION_ID.endsWith(".preview"))) && !activity.donations.adFree && activity.ads.ready) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.advertisement), style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.height(8.dp))
                DonationBanner(activity.ads)
                Spacer(Modifier.height(16.dp))
            }
        }
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (selected == null) {
                item {
                    Text(stringResource(R.string.explore_description), style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = vslice, onClick = { vslice = true }, label = { Text("V-Slice") })
                        FilterChip(selected = !vslice, onClick = { vslice = false }, label = { Text("Psych") })
                    }
                    Text(stringResource(R.string.explore_disclaimer), style = MaterialTheme.typography.bodySmall)
                }
                items(porters.filter { it.vslice == vslice }, key = { it.channelId }) { porter ->
                    Card(Modifier.fillMaxWidth().clickable { selected = porter }) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            AsyncImage(model = porter.avatar, contentDescription = null, modifier = Modifier.size(64.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                            Column(Modifier.weight(1f)) {
                                Text(porter.name, style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(if (porter.vslice) R.string.porter_vslice else R.string.porter_psych), style = MaterialTheme.typography.bodySmall)
                                Text("@${porter.handle}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            } else {
                val porter = selected!!
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { selected = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back_label)) }
                        Text(porter.name, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                        TextButton(onClick = { openWebLink(context, "https://www.youtube.com/@${porter.handle}") }) { Text(stringResource(R.string.explore_channel)) }
                    }
                    Text(stringResource(R.string.explore_recent), style = MaterialTheme.typography.bodyMedium)
                }
                when {
                    videos == null -> item { CircularProgressIndicator() }
                    videos?.isFailure == true -> item {
                        Text(stringResource(R.string.explore_load_error))
                        TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.cleanup_refresh)) }
                    }
                    videos?.getOrNull().isNullOrEmpty() -> item { Text(stringResource(R.string.explore_empty)) }
                    else -> items(videos!!.getOrThrow(), key = { it.id }) { video ->
                        Card(Modifier.fillMaxWidth().clickable { openWebLink(context, "https://www.youtube.com/watch?v=${video.id}") }) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                AsyncImage(model = "https://i.ytimg.com/vi/${video.id}/mqdefault.jpg", contentDescription = null,
                                    modifier = Modifier.width(128.dp).height(72.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
                                Text(video.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(112.dp)) }
        }
    }
}
