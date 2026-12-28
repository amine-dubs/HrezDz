package dz.hrez.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.unit.dp
import dz.hrez.app.R
import dz.hrez.app.catcher.AlarmSounds

private val LightScheme = lightColorScheme(
    primary = Green, onPrimary = Paper, background = Paper, onBackground = Ink,
    surface = Color(0xFFFFFCF5), onSurface = Ink, onSurfaceVariant = Color(0xFF5C6B63),
    outline = Color(0xFF9AA79F), outlineVariant = Color(0xFFE3DAC6), secondaryContainer = Color(0xFFE9E1CF),
    onSecondaryContainer = Ink, error = Red, surfaceVariant = Color(0xFFE9E1CF), tertiary = Saffron,
)
private val DarkScheme = darkColorScheme(
    primary = GreenDark, onPrimary = Color(0xFF06241A), background = Color(0xFF0D1613), onBackground = Color(0xFFEDE6D6),
    surface = Color(0xFF15211D), onSurface = Color(0xFFEDE6D6), onSurfaceVariant = Color(0xFFA3B2A9),
    outline = Color(0xFF63776C), outlineVariant = Color(0xFF263631), secondaryContainer = Color(0xFF22332D),
    onSecondaryContainer = Color(0xFFEDE6D6), error = Color(0xFFFF7A70), surfaceVariant = Color(0xFF22332D), tertiary = Saffron,
)

@Composable
fun HrezTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkScheme else LightScheme, content = content)
}

@Composable
fun HrezApp(onLanguageChanged: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var intro by rememberSaveable { mutableStateOf(!dz.hrez.app.data.Prefs.onboarded(ctx)) }
    var helpOpen by rememberSaveable { mutableStateOf(false) }
    var helpTopic by rememberSaveable { mutableStateOf<HelpTopic?>(null) }
    androidx.compose.runtime.LaunchedEffect(PhotoToOpen.ts) { if (PhotoToOpen.ts != 0L) helpOpen = false }
    if (intro) {
        Onboarding(onLanguageChanged) { dz.hrez.app.data.Prefs.setOnboarded(ctx); intro = false }
        return
    }
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalOpenHelp provides { t -> helpTopic = t; helpOpen = true }) {
            HrezScaffold(onLanguageChanged)
        }
        if (helpOpen) HelpScreen(helpTopic, onShowIntro = { helpOpen = false; intro = true }, onClose = { helpOpen = false })
    }
}

@Composable
private fun HrezScaffold(onLanguageChanged: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(PhotoToOpen.ts) { if (PhotoToOpen.ts != 0L) tab = 2 }
    // Back on another tab returns to the first one; Back there leaves the app.
    androidx.activity.compose.BackHandler(enabled = tab != 0) { tab = 0 }
    val openHelp = LocalOpenHelp.current
    val compact = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 480
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = if (compact) 4.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HrezMark(if (compact) 28.dp else 38.dp)
                    Spacer(Modifier.width(if (compact) 8.dp else 10.dp))
                    Wordmark(compact = compact)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.IconButton(onClick = { openHelp(null) }) {
                    Box(
                        Modifier.size(30.dp).border(2.dp, MaterialTheme.colorScheme.primary, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Text("?", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold) }
                }
                if (tab != 1) Button(
                    onClick = { tab = 1 },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = Color.White),
                ) { Text(stringResource(R.string.sos), fontWeight = FontWeight.ExtraBold) }
                }
            }
        },
        bottomBar = { HrezNavBar(tab, compact = compact) { tab = it } },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            Box(Modifier.weight(1f)) {
                when (tab) {
                    0 -> VaultTab(onGoCatch = { tab = 2 })
                    1 -> StolenTab()
                    2 -> CatchTab()
                    3 -> ChecklistTab(onGoVault = { tab = 0 })
                    else -> MoreTab(onLanguageChanged)
                }
            }
            // Ads only on calm screens. Never on the Stolen! screen or the intruder setup.
            if (tab == 0 || tab == 3 || tab == 4) dz.hrez.app.ads.AdBanner()
        }
    }
}

private data class NavItem(val index: Int, val label: Int, val icon: ImageVector?)

/**
 * Five tabs. The middle one (Catch, the premium feature) is the Hrez mark in a raised dark disc.
 * The strip above the bar stays empty so the disc never covers the ad banner.
 */
@Composable
private fun HrezNavBar(selected: Int, compact: Boolean = false, onSelect: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    val items = listOf(
        NavItem(0, R.string.tab_vault, Icons.Filled.Lock), NavItem(1, R.string.tab_stolen, Icons.Filled.Warning),
        NavItem(2, R.string.tab_catch, null), NavItem(3, R.string.tab_check, Icons.Filled.CheckCircle),
        NavItem(4, R.string.tab_more, Icons.Filled.Settings),
    )
    val barH = if (compact) 68.dp else 92.dp
    val surfaceH = if (compact) 56.dp else 70.dp
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(barH)) {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(surfaceH).background(c.surface))
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(1.dp).background(c.outlineVariant).offset(y = -(surfaceH - 1.dp)))
            Row(Modifier.fillMaxWidth().height(barH).padding(horizontal = 4.dp)) {
                items.forEach { item ->
                    val on = selected == item.index
                    Column(
                        Modifier.weight(1f).fillMaxHeight().selectable(on, role = Role.Tab, onClick = { onSelect(item.index) }),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (item.icon == null) {
                            Box(
                                Modifier.padding(top = if (compact) 2.dp else 2.dp).size(if (compact) 46.dp else 60.dp).shadow(6.dp, CircleShape).clip(CircleShape).background(Ink)
                                    .border(if (compact) 3.dp else 4.dp, if (on) c.primary else c.surface, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) { HrezMark(if (compact) 28.dp else 38.dp, plate = null) }
                            Spacer(Modifier.height(if (compact) 2.dp else 4.dp))
                        } else {
                            Spacer(Modifier.height(if (compact) 16.dp else 30.dp))
                            Box(
                                Modifier.width(if (compact) 46.dp else 54.dp).height(if (compact) 24.dp else 28.dp).clip(RoundedCornerShape(14.dp)).background(if (on) c.primary else Color.Transparent),
                                contentAlignment = Alignment.Center,
                            ) { Icon(item.icon, null, tint = if (on) c.onPrimary else c.onSurfaceVariant) }
                            Spacer(Modifier.height(if (compact) 1.dp else 3.dp))
                        }
                        OneLineText(
                            stringResource(item.label), color = if (on) c.primary else c.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (on) FontWeight.Bold else FontWeight.Normal),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.fillMaxWidth().windowInsetsBottomHeight(WindowInsets.navigationBars).background(c.surface))
    }
}


/** An intruder photo the owner asked for by tapping its notification, or 0. Cleared by the Catch tab once shown. */
object PhotoToOpen {
    const val EXTRA = "photo"
    var ts by androidx.compose.runtime.mutableLongStateOf(0L)
}

/** "Hrez", and for Arab users the Arabic "حرز" beneath it, stretched with a kashida (tatweel) so both lines are the same width. */
@Composable
private fun Wordmark(compact: Boolean = false) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val name = stringResource(R.string.app_name)
    val latin = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
    val arabicStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
    val target = remember(name, latin) { measurer.measure(name, latin).size.width }
    val arabic = remember(target, arabicStyle) {
        var best = "حرز"
        for (n in 0..16) {
            val t = "ح" + "ـ".repeat(n) + "رز"
            if (measurer.measure(t, arabicStyle).size.width <= target) best = t else break
        }
        best
    }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val language = ctx.resources.configuration.locales[0].language
    val forArabs = AlarmSounds.arabicFirst(language, AlarmSounds.suggested(dz.hrez.app.data.Country.of(ctx), language))
    Column {
        Text(name, style = latin)
        if (forArabs && !compact) Text(arabic, style = arabicStyle, maxLines = 1, softWrap = false)
    }
}
