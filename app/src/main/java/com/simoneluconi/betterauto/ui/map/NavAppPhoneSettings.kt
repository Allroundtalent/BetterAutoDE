package com.simoneluconi.betterauto.ui.map

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.simoneluconi.betterauto.settings.LauncherSettings
import com.simoneluconi.betterauto.ui.CarLabel
import com.simoneluconi.betterauto.ui.carClickable
import com.simoneluconi.betterauto.ui.theme.LocalCarColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

object NavPickerOpen {
    private var appContext: Context? = null
    fun bind(context: Context) { appContext = context.applicationContext }
    private val _open = MutableStateFlow(false)
    val open: StateFlow<Boolean> = _open
    fun show() {
        appContext?.let {  }
        _open.value = true
    }
    fun hide() { _open.value = false }
}

@Composable
fun navAppSummary(): String {
    val c = LocalContext.current
    val pkg by LauncherSettings.get(c).preferredNavPackage.collectAsStateWithLifecycle()
    return pkg?.let { appLabel(c, it) ?: it } ?: "Standard (automatisch)"
}

@Composable
fun NavAppPhoneSettings() {
    val c = LocalContext.current
    val s = remember(c) { LauncherSettings.get(c) }
    val sel by s.preferredNavPackage.collectAsStateWithLifecycle()
    val home by s.homeAddress.collectAsStateWithLifecycle()
    val work by s.workAddress.collectAsStateWithLifecycle()
    var homeInput by remember(home) { mutableStateOf(home.orEmpty()) }
    var workInput by remember(work) { mutableStateOf(work.orEmpty()) }
    val col = LocalCarColors.current
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CarLabel("Gespeicherte Ziele", 18.sp, col.text, weight = FontWeight.Bold)
        CarLabel(
            "Format: Stra\u00dfe Nr., PLZ Ort (z. B. Musterstra\u00dfe 12, 37247 Gro\u00dfalmerode) \u2013 f\u00fcr \u201efahr nach hause\u201c und \u201efahr zur arbeit\u201c.",
            12.sp,
            col.text2
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).background(col.surface, RoundedCornerShape(8.dp)).padding(10.dp)) {
                if (homeInput.isEmpty()) { CarLabel("Zuhause (Adresse)", 15.sp, col.text2) }
                BasicTextField(value = homeInput, onValueChange = { homeInput = it }, singleLine = true, textStyle = TextStyle(color = col.text, fontSize = 15.sp), modifier = Modifier.fillMaxWidth())
            }
            CarLabel("Speichern", 15.sp, col.text, weight = FontWeight.Bold, modifier = Modifier.background(col.surface, RoundedCornerShape(8.dp)).carClickable(RoundedCornerShape(8.dp), "Zuhause speichern") { s.setHomeAddress(homeInput) }.padding(horizontal = 12.dp, vertical = 10.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).background(col.surface, RoundedCornerShape(8.dp)).padding(10.dp)) {
                if (workInput.isEmpty()) { CarLabel("Arbeit (Adresse)", 15.sp, col.text2) }
                BasicTextField(value = workInput, onValueChange = { workInput = it }, singleLine = true, textStyle = TextStyle(color = col.text, fontSize = 15.sp), modifier = Modifier.fillMaxWidth())
            }
            CarLabel("Speichern", 15.sp, col.text, weight = FontWeight.Bold, modifier = Modifier.background(col.surface, RoundedCornerShape(8.dp)).carClickable(RoundedCornerShape(8.dp), "Arbeit speichern") { s.setWorkAddress(workInput) }.padding(horizontal = 12.dp, vertical = 10.dp))
        }
        NavList(c, sel, s::setPreferredNavPackage, Modifier)
    }
}

@Composable
fun NavAppPickerOverlay() {
    val open by NavPickerOpen.open.collectAsStateWithLifecycle()
    if (!open) return
    val c = LocalContext.current
    val s = remember(c) { LauncherSettings.get(c) }
    val sel by s.preferredNavPackage.collectAsStateWithLifecycle()
    val col = LocalCarColors.current

    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.6f)).carClickable(RectangleShape, "Schließen") { NavPickerOpen.hide() }, contentAlignment = Alignment.Center) {
        Column(Modifier.fillMaxWidth(0.75f).background(col.surface, RoundedCornerShape(16.dp)).carClickable(RoundedCornerShape(16.dp), "Dialog") {}.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CarLabel("Bevorzugte Navigation", 20.sp, col.text, weight = FontWeight.Bold)
            NavList(c, sel, { pkg ->
                s.setPreferredNavPackage(pkg)
                NavPickerOpen.hide()
                
            }, Modifier)
        }
    }
}

@Composable
private fun NavList(c: Context, sel: String?, onPick: (String?) -> Unit, m: Modifier) {
    val col = LocalCarColors.current
    val allApps = remember(c) { listLaunchableApps(c) }
    val navApps = remember(allApps, sel, c) {
        val strict = listInstalledNavApps(c).toMap()
        allApps.filter { (pkg, _) -> pkg in strict || pkg == sel }
    }
    Column(m, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            CarLabel(
                "Standard-Navi-App",
                14.sp,
                col.text2,
                weight = FontWeight.SemiBold,
            )
            CarLabel(
                sel?.let { "Standard: ${appLabel(c, it) ?: it}" } ?: "Kein Standard gewählt (automatisch)",
                12.sp,
                if (sel != null) col.focus else col.text2,
            )
        }
        if (navApps.isEmpty()) {
            CarLabel("Keine Navi-App auf dem Smartphone erkannt.", 13.sp, col.text2)
        } else {
            navApps.forEach { (p, l) ->
                val isDefault = sel == p
                NavRow(l, p, isDefault) { onPick(if (isDefault) null else p) }
            }
        }
    }
}

@Composable
private fun NavRow(title: String, sub: String, active: Boolean, onClick: () -> Unit) {
    val col = LocalCarColors.current
    val sh = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (active) col.focus.copy(alpha = 0.2f) else col.surface, sh)
            .carClickable(sh, title, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(18.dp)
                .background(if (active) col.focus else Color.Transparent, CircleShape)
                .border(2.dp, if (active) col.focus else col.line, CircleShape)
        )
        Column(Modifier.weight(1f)) {
            CarLabel(title, 16.sp, col.text, weight = FontWeight.SemiBold)
            CarLabel(sub, 12.sp, col.text2)
        }
        CarLabel(
            if (active) "Standard" else "Als Standard",
            13.sp,
            if (active) col.focus else col.text2,
            weight = FontWeight.Bold,
        )
    }
}

private fun queryNavIntentPackages(c: Context): Set<String> {
    val pm = c.packageManager
    val uris = listOf("geo:0,0", "google.navigation:q=0,0")
    val pkgs = mutableSetOf<String>()
    for (u in uris) {
        val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(u))
        pm.queryIntentActivities(intent, 0).forEach { r ->
            r.activityInfo?.packageName?.let { pkgs.add(it) }
        }
    }
    return pkgs
}

private fun listLaunchableApps(c: Context): List<Pair<String, String>> {
    val pm = c.packageManager
    val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(i, 0).mapNotNull { r ->
        val p = r.activityInfo?.packageName ?: return@mapNotNull null
        p to (r.loadLabel(pm)?.toString() ?: p)
    }.distinctBy { it.first }.sortedBy { it.second.lowercase() }
}

private fun appLabel(c: Context, pkg: String): String? = try {
    c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(pkg, 0)).toString()
} catch (_: Exception) { null }

private fun isLikelyNavApp(pkg: String, label: String): Boolean {
    val p = pkg.lowercase()
    val l = label.lowercase()
    val exact = setOf("com.google.android.apps.maps", "com.waze", "com.tomtom.gplay.navapp", "net.osmand", "net.osmand.plus", "com.here.app.maps", "com.generalmagic.magicearth", "com.sygic.aura", "com.petalmaps.android")
    if (p in exact) return true
    return listOf("maps", "navi", "navigation", "gps", "route", "waze", "tomtom", "osmand", "here", "sygic", "petal", "horizon").any { p.contains(it) || l.contains(it) }
}

private fun isExcludedTransitNavApp(pkg: String, label: String): Boolean {
    val p = pkg.lowercase()
    val l = label.lowercase()
    val blocked = listOf(
        "fahrplan", "efa", "öpnv", "oepnv", "transit", "ticket", "bahn",
        "db navigator", "nvvmobil", "nvv mobil", "nvv"
    )
    return blocked.any { p.contains(it) || l.contains(it) }
}

private fun isStrictNavCandidate(pkg: String, label: String, intentPkgs: Set<String>): Boolean {
    if (isExcludedTransitNavApp(pkg, label)) return false
    val p = pkg.lowercase()
    val l = label.lowercase()
    val exact = setOf(
        "com.google.android.apps.maps",
        "com.waze",
        "com.tomtom.gplay.navapp",
        "net.osmand",
        "net.osmand.plus",
        "com.here.app.maps",
        "com.generalmagic.magicearth",
        "com.sygic.aura",
        "com.petalmaps.android"
    )
    if (p in exact) return true
    val strongKeywords = listOf("horizon", "osmand", "waze", "tomtom", "sygic", "here", "petal", "navigation", "satnav")
    if (strongKeywords.any { p.contains(it) || l.contains(it) }) return true
    val hasMapOrNaviWord = p.contains("maps") || l.contains("maps") || l.contains("navi")
    return pkg in intentPkgs && hasMapOrNaviWord
}

internal fun listInstalledNavApps(c: Context): List<Pair<String, String>> {
    val allApps = listLaunchableApps(c)
    val intentPkgs = queryNavIntentPackages(c)
    return allApps.filter { (pkg, lbl) -> isStrictNavCandidate(pkg, lbl, intentPkgs) }
}

internal fun navAppDisplayLabel(c: Context, pkg: String?): String? {
    val target = pkg?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return appLabel(c, target) ?: target
}

internal fun resolveNavTargetPackage(c: Context, preferredPkg: String?): String? {
    val pref = preferredPkg?.trim()?.takeIf { it.isNotEmpty() }
    if (pref != null) return pref
    return listInstalledNavApps(c).firstOrNull()?.first
}
