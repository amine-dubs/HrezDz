package dz.hrez.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dz.hrez.app.R
import dz.hrez.app.data.Rules
import kotlinx.coroutines.launch

/** The help topics. Screens show a short line or nothing; the full explanation lives here. */
enum class HelpTopic(val title: Int) {
    OVERVIEW(R.string.help_overview_title), VAULT(R.string.vault_title), PHOTO(R.string.catch_title),
    ALARM(R.string.alarm_title), EMAIL(R.string.em_title), SETUP(R.string.setup_title),
    STOLEN(R.string.stolen_title), PREMIUM(R.string.prem_title), PRIVACY(R.string.privacy_title),
}

/** Opens the Help screen at a topic. Provided by HrezApp. */
val LocalOpenHelp = compositionLocalOf<(HelpTopic?) -> Unit> { {} }

/** A small ⓘ that opens Help at the given topic. */
@Composable
fun HelpButton(topic: HelpTopic) {
    val open = LocalOpenHelp.current
    IconButton(onClick = { open(topic) }, modifier = Modifier.size(36.dp)) {
        Icon(Icons.Filled.Info, stringResource(R.string.help_more), tint = MaterialTheme.colorScheme.primary)
    }
}

/** A screen title with its ⓘ. */
@Composable
fun TitleWithHelp(text: String, topic: HelpTopic) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.weight(1f)) { Title(text) }
    HelpButton(topic)
}

@Composable
private fun TopicBody(topic: HelpTopic) {
    @Composable fun P(id: Int) = Text(stringResource(id), style = MaterialTheme.typography.bodyMedium)
    @Composable fun Pair(title: Int, body: Int) = Column {
        Text(stringResource(title), fontWeight = FontWeight.SemiBold)
        Muted(stringResource(body))
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (topic) {
            HelpTopic.OVERVIEW -> { P(R.string.help_overview); P(R.string.ob2_body); P(R.string.ob3_body); P(R.string.ob4_body) }
            HelpTopic.VAULT -> { P(R.string.vault_sub); P(R.string.bk_help); P(R.string.proof_sub); P(R.string.decl_sub) }
            HelpTopic.PHOTO -> { P(R.string.catch_sub); P(R.string.alarm_counts); P(R.string.help_photo_notice) }
            HelpTopic.ALARM -> { P(R.string.alarm_sub); P(R.string.alarm_counts); P(R.string.help_count_reset); P(R.string.alarm_hint) }
            HelpTopic.EMAIL -> { P(R.string.em_sub) }
            HelpTopic.SETUP -> {
                Pair(R.string.setup_admin, R.string.setup_admin_body); Pair(R.string.setup_camera, R.string.setup_camera_body)
                Pair(R.string.setup_location, R.string.setup_location_body); Pair(R.string.setup_notif, R.string.setup_notif_body)
                Pair(R.string.setup_overlay, R.string.setup_overlay_body); Pair(R.string.setup_exact, R.string.setup_exact_body)
                Pair(R.string.setup_autostart, R.string.setup_autostart_body); Pair(R.string.setup_battery, R.string.setup_battery_body)
            }
            HelpTopic.STOLEN -> { P(R.string.stolen_sub); P(R.string.step_1_body) }
            HelpTopic.PREMIUM -> Text(stringResource(R.string.prem_ads_note, Rules.ADS_NEEDED), style = MaterialTheme.typography.bodyMedium)
            HelpTopic.PRIVACY -> { P(R.string.privacy_body) }
        }
    }
}

/** Full-screen help: every topic as an open/close row. The one asked for starts open. */
@Composable
fun HelpScreen(start: HelpTopic?, onShowIntro: () -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    var open by remember(start) { mutableStateOf(start) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Title(stringResource(R.string.help_title)) }
            TextButton(onClick = onClose) { Text(stringResource(R.string.close)) }
        }
        val scroll = rememberScrollState()
        var startY by remember(start) { mutableStateOf<Int?>(null) }
        // Bring the topic Help was opened on into view.
        LaunchedEffect(startY) { startY?.let { scroll.animateScrollTo(it) } }
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            HelpTopic.entries.forEach { t ->
                Box(if (t == start && start != HelpTopic.entries.first()) Modifier.onGloballyPositioned { c ->
                    if (startY == null) startY = c.positionInParent().y.toInt()
                } else Modifier) { HrezCard {
                    val stateLabel = stringResource(if (open == t) R.string.state_expanded else R.string.state_collapsed)
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable(role = Role.Button) { open = if (open == t) null else t }
                            .semantics { stateDescription = stateLabel },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(t.title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(if (open == t) "▲" else "▼", color = MaterialTheme.colorScheme.primary)
                    }
                    if (open == t) TopicBody(t)
                } }
            }
            OutlinedButton(onClick = onShowIntro, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.help_intro_again)) }
            Spacer(Modifier.height(16.dp))
        }
    } }
}

private data class Page(val title: Int, val body: Int, val icon: (@Composable () -> Unit))

/** First start: four short pages, then the app. Can be shown again from Help. */
@Composable
fun Onboarding(onLanguageChanged: () -> Unit, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    @Composable fun Disc(content: @Composable () -> Unit) = Box(
        Modifier.size(120.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) { content() }
    val pages = listOf(
        Page(R.string.ob1_title, R.string.ob1_body) { Disc { HrezMark(72.dp) } },
        Page(R.string.ob2_title, R.string.ob2_body) { Disc { Icon(Icons.Filled.Lock, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary) } },
        Page(R.string.ob3_title, R.string.ob3_body) { Disc { HrezMark(72.dp, plate = null) } },
        Page(R.string.ob4_title, R.string.ob4_body) { Disc { Icon(Icons.Filled.Warning, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.error) } },
    )
    val pager = rememberPagerState { pages.size }
    val last = pager.currentPage == pages.lastIndex
    val conf = LocalConfiguration.current
    val wideShort = conf.screenHeightDp < 480 && conf.screenWidthDp > conf.screenHeightDp
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = if (wideShort) 4.dp else 20.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (!last) TextButton(onClick = onDone) { Text(stringResource(R.string.ob_skip)) }
        }
        HorizontalPager(pager, Modifier.weight(1f)) { i ->
            val p = pages[i]
            @Composable fun Words() {
                Text(
                    stringResource(p.title), style = MaterialTheme.typography.headlineMedium, fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(p.body), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (i == 0) {
                    // Language first, so the rest of the pages are read in the right one.
                    Spacer(Modifier.height(24.dp))
                    LanguageButton(onLanguageChanged)
                    Spacer(Modifier.height(20.dp))
                    Text(
                        stringResource(R.string.ob_country), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    CountryButton()
                }
            }
            if (wideShort) {
                // Landscape: icon beside the words, so nothing falls below the screen.
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(0.35f), contentAlignment = Alignment.Center) { p.icon() }
                    Box(Modifier.weight(0.65f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        Column(
                            Modifier.verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) { Words() }
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    p.icon()
                    Spacer(Modifier.height(28.dp))
                    Words()
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = if (wideShort) 6.dp else 16.dp), horizontalArrangement = Arrangement.Center) {
            pages.indices.forEach { i ->
                Box(
                    Modifier.padding(4.dp).size(if (i == pager.currentPage) 10.dp else 8.dp).clip(CircleShape)
                        .background(if (i == pager.currentPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                )
            }
        }
        Button(
            onClick = { if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text(stringResource(if (last) R.string.ob_start else R.string.ob_next), fontWeight = FontWeight.Bold) }
    } }
}
