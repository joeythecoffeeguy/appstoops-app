package com.orion.store.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orion.store.R
import com.orion.store.data.AppItem
import com.orion.store.data.SiteFacts

// AppStoops: the parts of an app's page that come from the site's own facts about its copy
// (the owner's note, the features list, "does it work", the licence, the version before this one).

/** "Good to know": what the owner wrote about this app. */
@Composable
fun SiteNote(note: String) = Column(Modifier.fillMaxWidth()) {
    val cs = MaterialTheme.colorScheme
    SectionTitle(stringResource(R.string.site_good_to_know), Modifier.padding(top = 20.dp))
    Row(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(cs.tertiaryContainer).padding(16.dp).testTag("site:note")) {
        Icon(Sym.Lightbulb, null, Modifier.size(22.dp), tint = cs.onTertiaryContainer); Spacer(Modifier.width(12.dp))
        Text(note, style = MaterialTheme.typography.bodyMedium, color = cs.onTertiaryContainer)
    }
}

/** The features list, one group at a time; the first group starts open. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SiteFeatures(vm: MainViewModel, app: AppItem, f: SiteFacts) = Column(Modifier.fillMaxWidth()) {
    val cs = MaterialTheme.colorScheme
    var open by rememberSaveable(app.id) { mutableStateOf(0) }
    SectionTitle(stringResource(R.string.site_features), Modifier.padding(top = 20.dp))
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        f.features.forEachIndexed { i, g ->
            SegmentedListItem({ open = if (open == i) -1 else i; vm.haptic(H.SELECTION) }, ListItemDefaults.segmentedShapes(i, f.features.size), Modifier.testTag("site:features:$i"),
                colors = ListItemDefaults.segmentedColors(containerColor = if (open == i) cs.secondaryContainer else cs.surfaceContainer),
                leadingContent = { IconBox(Sym.Star) }, trailingContent = { Icon(Sym.ExpandMore, null) },
                supportingContent = { Text(pluralStringResourceSafe(g.items.size), maxLines = 1) }) { Text(g.title.ifBlank { stringResource(R.string.site_features) }, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            AnimatedVisibility(open == i) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    g.items.forEach { Row { Text("•", Modifier.width(16.dp), color = cs.primary); Text(it, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant) } }
                }
            }
        }
    }
}

@Composable private fun pluralStringResourceSafe(n: Int) = if (n == 1) stringResource(R.string.site_feature_1) else stringResource(R.string.site_features_n, n)

/**
 * "Does this version work for you?" on the page of an installed app. [said] is this phone's answer for this version
 * ("yes" / "no" / ""), read from the observed settings by the caller. One answer per version.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SiteWorks(vm: MainViewModel, app: AppItem, f: SiteFacts, said: String) = Column(Modifier.fillMaxWidth()) {
    val cs = MaterialTheme.colorScheme
    SectionTitle(stringResource(R.string.site_works_title), Modifier.padding(top = 20.dp))
    Row(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton({ vm.worked(app, true) }, modifier = Modifier.weight(1f).testTag("site:works:yes"), enabled = said.isEmpty(), shapes = ButtonDefaults.shapes()) {
            Icon(Sym.CheckCircle, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.site_works_yes))
        }
        OutlinedButton({ vm.worked(app, false) }, modifier = Modifier.weight(1f).testTag("site:works:no"), enabled = said.isEmpty(), shapes = ButtonDefaults.shapes()) {
            Icon(Sym.Close, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.site_works_no))
        }
    }
    val total = f.worksYes + f.worksNo
    val line = when {
        said == "yes" -> stringResource(R.string.site_works_said_yes)
        said == "no" -> stringResource(R.string.site_works_said_no)
        total > 0 -> stringResource(R.string.site_works_count, f.worksYes, total)
        else -> stringResource(R.string.site_works_hint)
    }
    Text(line, Modifier.padding(horizontal = 20.dp).padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
}

/** Rows for the "Source and safety" block: the licence with the source link, and the version before this one. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SiteRows(vm: MainViewModel, app: AppItem, f: SiteFacts, showSource: Boolean) {
    val cs = MaterialTheme.colorScheme
    var ask by remember(app.id) { mutableStateOf(false) }
    val src = app.officialSite?.takeIf { showSource || f.license.isNotBlank() }
    val prev = f.previous
    if (src == null && f.license.isBlank() && prev == null) return
    val n = (if (src != null || f.license.isNotBlank()) 1 else 0) + (if (prev != null) 1 else 0); var at = 0
    Column(Modifier.padding(horizontal = 16.dp).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        if (src != null || f.license.isNotBlank()) SegmentedListItem({ src?.let { vm.haptic(H.SELECTION); vm.tracker.open(it) } }, ListItemDefaults.segmentedShapes(at++, n), Modifier.testTag("site:oss"),
            colors = ListItemDefaults.segmentedColors(containerColor = cs.surfaceContainer), leadingContent = { IconBox(Sym.Code, cs.tertiary) },
            trailingContent = { if (src != null) Icon(Sym.OpenInNew, null) },
            supportingContent = { Text(if (src != null) stringResource(R.string.site_view_source) else stringResource(R.string.site_license), maxLines = 1) }) {
            Text(if (f.license.isNotBlank()) stringResource(R.string.site_open_source_license, f.license) else stringResource(R.string.site_open_source), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (prev != null) SegmentedListItem({ vm.haptic(H.SELECTION); ask = true }, ListItemDefaults.segmentedShapes(at, n), Modifier.testTag("site:prev"),
            colors = ListItemDefaults.segmentedColors(containerColor = cs.surfaceContainer), leadingContent = { IconBox(Sym.History, cs.secondary) }, trailingContent = { Icon(Sym.ChevronRight, null) },
            supportingContent = { Text(stringResource(R.string.site_prev_desc), maxLines = 1, overflow = TextOverflow.Ellipsis) }) {
            Text(stringResource(R.string.site_prev_title, prev.version), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    if (ask && prev != null) AlertDialog({ ask = false }, icon = { Icon(Sym.History, null) }, title = { Text(stringResource(R.string.site_prev_title, prev.version)) },
        text = { Text(stringResource(R.string.site_prev_ask, app.name, prev.version)) },
        confirmButton = { TextButton({ ask = false; vm.download(app, prev.url) }) { Text(stringResource(R.string.site_prev_get)) } },
        dismissButton = { TextButton({ ask = false }) { Text(stringResource(R.string.common_cancel)) } })
}
