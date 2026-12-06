package com.simoneluconi.betterauto.ui.map

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.simoneluconi.betterauto.EventLog
import com.simoneluconi.betterauto.PillButton
import com.simoneluconi.betterauto.R
import com.simoneluconi.betterauto.settings.LauncherSettings
import com.simoneluconi.betterauto.ui.CarLabel
import com.simoneluconi.betterauto.ui.theme.LocalCarColors

private data class LaunchableNavApp(val packageName: String, val label: String)

private fun queryLaunchableApps(context: Context): List<LaunchableNavApp> {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(intent, 0).mapNotNull { info ->
        val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
        if (pkg == context.packageName) return@mapNotNull null
        val label = info.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
        LaunchableNavApp(pkg, label)
    }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }
}

private fun resolveAppLabel(context: Context, packageName: String): String = runCatching {
    val pm = context.packageManager
    val appInfo = pm.getApplicationInfo(packageName, 0)
    pm.getApplicationLabel(appInfo)?.toString()?.takeIf { it.isNotBlank() } ?: packageName
}.getOrDefault(packageName)

@Composable
fun navAppSummary(): String {
    val context = LocalContext.current
    val settings = remember { LauncherSettings.get(context) }
    val pkg by settings.preferredNavPackage.collectAsStateWithLifecycle()
    return pkg?.let { resolveAppLabel(context, it) } ?: stringResource(R.string.apps_native)
}

@Composable
fun NavAppPhoneSettings() {
    val colors = LocalCarColors.current
    val context = LocalContext.current
    val settings = remember { LauncherSettings.get(context) }
    val selectedPkg by settings.preferredNavPackage.collectAsStateWithLifecycle()
    val apps = remember(context) { queryLaunchableApps(context) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CarLabel(selectedPkg?.let { resolveAppLabel(context, it) } ?: stringResource(R.string.apps_native), 15.sp, colors.text, weight = FontWeight.Bold, maxLines = 2)
        if (selectedPkg != null) {
            PillButton(label = stringResource(R.string.apps_native), primary = false, onClick = { settings.setPreferredNavPackage(null); EventLog.log("Navigation: reset preferred nav app") })
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            apps.forEach { app ->
                val isSelected = app.packageName == selectedPkg
                Row(modifier = Modifier.fillMaxWidth().clickable { settings.setPreferredNavPackage(app.packageName); EventLog.log("Navigation: selected preferred nav app ${app.packageName}") }.padding(vertical = 8.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        CarLabel(app.label, 15.sp, if (isSelected) colors.focus else colors.text, weight = if (isSelected) FontWeight.ExtraBold else FontWeight.Bold, maxLines = 1)
                        CarLabel(app.packageName, 12.sp, colors.text2, maxLines = 1)
                    }
                    if (isSelected) { CarLabel("✓", 15.sp, colors.focus, weight = FontWeight.ExtraBold) }
                }
            }
        }
    }
}
