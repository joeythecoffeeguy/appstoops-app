package com.orion.store.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orion.store.R
import com.orion.store.data.Inbox
import com.orion.store.data.InboxItem

/** The bell in the top bar, with the number still unread. */
@Composable
fun InboxButton(vm: MainViewModel) {
    val unread = Inbox.unread(LocalD.current.inbox)
    IconButton({ vm.haptic(H.LIGHT); vm.open(Overlay.INBOX) }, Modifier.testTag("bell")) {
        BadgedBox({ if (unread > 0) Badge(Modifier.offset(x = (-2).dp, y = 4.dp)) { Text(if (unread > 99) "99+" else "$unread") } }) {
            Icon(if (unread > 0) Sym.NotificationsFilled else Sym.Notifications, stringResource(R.string.inbox_notifications),
                tint = if (unread > 0) MaterialTheme.colorScheme.primary else LocalContentColor.current)
        }
    }
}

/** Every notice the store showed, newest first: "This week" and "Older". A tap opens the app it names, or unfolds the text. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun InboxSheet(vm: MainViewModel, onDismiss: () -> Unit) = OrionSheet(onDismiss) {
    val list = LocalD.current.inbox; val cs = MaterialTheme.colorScheme
    val unread = Inbox.unread(list); val now = remember(list) { System.currentTimeMillis() }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    SheetTitle(stringResource(R.string.inbox_notifications), Sym.Notifications,
        if (list.isEmpty()) stringResource(R.string.settings_all_caught_up) else if (unread == 0) stringResource(R.string.inbox_all_read) else stringResource(R.string.inbox_unread, unread))
    if (list.isEmpty()) { EmptyState(Sym.NotificationsOff, stringResource(R.string.inbox_empty), stringResource(R.string.inbox_empty_desc), Modifier.navigationBarsPadding()); return@OrionSheet }
    Row(Modifier.padding(horizontal = 16.dp)) {
        TextButton({ vm.haptic(H.SELECTION); vm.inboxReadAll() }, enabled = unread > 0) { Text(stringResource(R.string.inbox_mark_all)) }
        TextButton({ vm.haptic(H.SELECTION); vm.inboxClear() }) { Text(stringResource(R.string.inbox_clear)) }
    }
    val (week, older) = remember(list, now) { list.partition { Inbox.thisWeek(it, now) } }
    val colors = ListItemDefaults.segmentedColors(containerColor = cs.surfaceContainerHigh)
    LazyColumn(Modifier.weight(1f, false).fillMaxWidth().navigationBarsPadding(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        listOf(R.string.inbox_this_week to week, R.string.inbox_older to older).forEach { (title, rows) ->
            if (rows.isEmpty()) return@forEach
            item(key = "head-$title") { Text(stringResource(title), Modifier.padding(start = 12.dp, top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmallEmphasized, color = cs.primary) }
            itemsIndexed(rows, key = { _, it -> it.id }) { idx, it ->
                InboxRow(vm, it, now, ListItemDefaults.segmentedShapes(idx, rows.size), colors, open == it.id) { open = if (open == it.id) null else it.id }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun InboxRow(vm: MainViewModel, item: InboxItem, now: Long, shapes: ListItemShapes, colors: ListItemColors, unfolded: Boolean, unfold: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val app = remember(item.target, vm.lookup) { Inbox.appId(item.target)?.let(vm::findAnyApp) }
    var menu by remember { mutableStateOf(false) }
    SegmentedListItem({ vm.haptic(H.LIGHT); if (app != null) vm.inboxOpen(item) else { vm.inboxMark(item, true); unfold() } }, shapes, Modifier.testTag("inbox:${item.id}"), colors = colors,
        leadingContent = { if (app != null) AppIcon(app, 44.dp) else TonalIcon(if (item.kind == Inbox.KIND_NEWS) Sym.Campaign else Sym.SystemUpdate, if (item.kind == Inbox.KIND_NEWS) Blue else Safe) },
        supportingContent = {
            Column {
                Text(item.text, maxLines = if (unfolded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
                Text(inboxAge(item.at, now), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!item.read) Box(Modifier.size(10.dp).background(cs.primary, CircleShape))
                Box {
                    IconButton({ menu = true }) { Icon(Sym.MoreVert, stringResource(R.string.inbox_more)) }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text(stringResource(if (item.read) R.string.inbox_mark_unread else R.string.inbox_mark_read)) }, { menu = false; vm.inboxMark(item, !item.read) })
                        DropdownMenuItem({ Text(stringResource(R.string.inbox_delete)) }, { menu = false; vm.inboxDelete(item) })
                    }
                }
            }
        }) { Text(item.title, style = MaterialTheme.typography.titleMedium, fontWeight = if (item.read) FontWeight.Normal else FontWeight.Bold, maxLines = if (unfolded) 4 else 1, overflow = TextOverflow.Ellipsis) }
}

@Composable
private fun inboxAge(at: Long, now: Long): String {
    val mins = ((now - at) / 60_000).coerceAtLeast(0)
    return when {
        mins < 1 -> stringResource(R.string.inbox_now)
        mins < 60 -> stringResource(R.string.inbox_min, mins.toInt())
        mins < 24 * 60 -> stringResource(R.string.inbox_hours, (mins / 60).toInt())
        else -> stringResource(R.string.inbox_days, (mins / 1440).toInt())
    }
}
