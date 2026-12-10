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
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HrezMark(38.dp)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
                        Text("حرز", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Button(
                    onClick = { tab = 1 },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = Color.White),
                ) { Text(stringResource(R.string.sos), fontWeight = FontWeight.ExtraBold) }
            }
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                val items = listOf(
                    Triple(Icons.Filled.Lock, R.string.tab_vault, 0), Triple(Icons.Filled.Warning, R.string.tab_stolen, 1),
                    Triple(Icons.Filled.Face, R.string.tab_catch, 2), Triple(Icons.Filled.CheckCircle, R.string.tab_check, 3),
                    Triple(Icons.Filled.Settings, R.string.tab_more, 4),
                )
                items.forEach { (icon, label, idx) ->
                    NavigationBarItem(
                        selected = tab == idx, onClick = { tab = idx },
                        icon = { Icon(icon, null) },
                        label = { Text(stringResource(label), maxLines = 1, style = MaterialTheme.typography.labelSmall) },
                        colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primary, selectedIconColor = MaterialTheme.colorScheme.onPrimary, selectedTextColor = MaterialTheme.colorScheme.primary),
                    )
                }
            }
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            Box(Modifier.weight(1f)) {
                when (tab) {
                    0 -> VaultTab()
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
