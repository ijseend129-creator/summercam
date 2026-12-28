package nl.summercam.ui

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val MenuBlue = Color(0xFF12366B)

@Composable
private fun MenuRow(text: String, value: String = "", onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text, color = Color.White, fontSize = 17.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
        Text(value, color = Color(0xFFFFD34D), fontSize = 17.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
    }
}

private fun Context.isHomeApp(): Boolean {
    val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    return packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == packageName
}

/** Het ouderwetse blauwe cameramenu. */
@Composable
fun CameraMenu(filter: String, stamp: Boolean, onFilter: () -> Unit, onStamp: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    var isDefault by remember { mutableStateOf(context.isHomeApp()) }
    val askRole = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isDefault = context.isHomeApp()
    }
    Column(Modifier.fillMaxSize().background(MenuBlue)) {
        Text(
            "MENU", Modifier.fillMaxWidth().background(Color(0xFF0A2246)).padding(12.dp),
            color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center
        )
        MenuRow("Filter", filter, onFilter)
        MenuRow("Datumstempel", if (stamp) "AAN" else "UIT", onStamp)
        MenuRow("Startscherm", if (isDefault) "INGESTELD" else "INSTELLEN ›") {
            if (!isDefault) {
                val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    context.getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_HOME)
                } else {
                    Intent(Settings.ACTION_HOME_SETTINGS)
                }
                runCatching { askRole.launch(intent) }
            }
        }
        MenuRow("Terug naar camera", "", onClose)
    }
}

private class AppEntry(val label: String, val component: ComponentName, val icon: ImageBitmap)

private fun loadApps(context: Context): List<AppEntry> {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(intent, 0)
        .filter { it.activityInfo.packageName != context.packageName }
        .map {
            AppEntry(
                it.loadLabel(pm).toString(),
                ComponentName(it.activityInfo.packageName, it.activityInfo.name),
                it.loadIcon(pm).toBitmap(128, 128).asImageBitmap()
            )
        }
        .sortedBy { it.label.lowercase() }
}

private fun Context.tryStart(intent: Intent) {
    runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Geheim menu: de andere apps, op het schermpje van de camera. */
@Composable
fun SecretApps(onClose: () -> Unit) {
    val context = LocalContext.current
    val apps by produceState(emptyList<AppEntry>()) {
        value = withContext(Dispatchers.IO) { loadApps(context) }
    }
    Column(Modifier.fillMaxSize().background(Paper)) {
        Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Sluit", color = Pink, onClick = onClose)
            Pill("Instellingen", color = Sea) { context.tryStart(Intent(Settings.ACTION_SETTINGS)) }
            Pill("Ander startscherm", color = Sea) { context.tryStart(Intent(Settings.ACTION_HOME_SETTINGS)) }
        }
        LazyVerticalGrid(GridCells.Fixed(5), Modifier.fillMaxSize().padding(4.dp)) {
            items(apps, key = { it.component.flattenToString() }) { app ->
                Column(
                    Modifier.fillMaxWidth().clickable {
                        context.tryStart(
                            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(app.component)
                        )
                    }.padding(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Image(app.icon, null, Modifier.size(48.dp))
                    Text(
                        app.label, color = Ink, fontSize = 11.sp, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}
