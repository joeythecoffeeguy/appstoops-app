package com.orion.store.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orion.store.R
import com.orion.store.data.DataState
import com.orion.store.data.Poll
import com.orion.store.data.Polls
import com.orion.store.data.Settings
import com.orion.store.data.TeamChat

/** The AppStoops account on the profile sheet: sign in or who is signed in, then Polls and Message the team. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AccountCard(vm: MainViewModel, s: Settings, d: DataState) {
    val cs = MaterialTheme.colorScheme; val inAcc = s.authRefresh.isNotEmpty()
    val colors = ListItemDefaults.segmentedColors(containerColor = cs.surfaceContainerHigh)
    var confirm by remember { mutableStateOf(false) }
    val waiting = Polls.waiting(vm.polls); val unread = TeamChat.unread(d.teamChat, s.chatSeen)
    data class R5(val tag: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val tint: androidx.compose.ui.graphics.Color, val title: String, val desc: String, val badge: Int, val go: () -> Unit)
    fun leave(next: () -> Unit) { vm.haptic(H.LIGHT); vm.close(Overlay.PROFILE_STATS); next() }
    val rows = buildList {
        if (inAcc) add(R5("acc:me", Sym.Person, Safe, s.authName.ifEmpty { stringResource(R.string.acc_signed_in) }, s.authEmail, 0) {})
        else {
            add(R5("acc:signin", Sym.Login, Blue, stringResource(R.string.acc_sign_in), stringResource(R.string.acc_sign_in_desc), 0) { vm.signIn("") })
            add(R5("acc:signup", Sym.Person, Blue, stringResource(R.string.acc_create), stringResource(R.string.acc_create_desc), 0) { vm.signIn("", signUp = true) })
        }
        add(R5("acc:polls", Sym.Forum, cs.tertiary, stringResource(R.string.acc_polls), stringResource(R.string.acc_polls_desc), waiting) { leave { vm.openPolls() } })
        add(R5("acc:chat", Sym.Chat, cs.primary, stringResource(R.string.acc_chat), stringResource(R.string.acc_chat_desc), unread) { leave { vm.openChat() } })
        if (inAcc) {
            add(R5("acc:signout", Sym.Lock, cs.onSurfaceVariant, stringResource(R.string.acc_sign_out), stringResource(R.string.acc_sign_out_desc), 0) { vm.signOut() })
            add(R5("acc:delete", Sym.Delete, cs.error, stringResource(R.string.acc_delete), stringResource(R.string.acc_delete_desc), 0) { confirm = true })
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        Text(stringResource(R.string.acc_title), Modifier.padding(start = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmallEmphasized, color = cs.primary)
        rows.forEachIndexed { i, r ->
            SegmentedListItem(r.go, ListItemDefaults.segmentedShapes(i, rows.size), Modifier.testTag(r.tag), colors = colors,
                leadingContent = { TonalIcon(r.icon, r.tint) },
                supportingContent = { if (r.desc.isNotEmpty()) Text(r.desc, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                trailingContent = { if (r.badge > 0) Badge { Text("${r.badge}") } }) { Text(r.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
    if (confirm) AlertDialog({ confirm = false }, icon = { Icon(Sym.Delete, null) }, title = { Text(stringResource(R.string.acc_delete)) }, text = { Text(stringResource(R.string.acc_delete_ask)) },
        confirmButton = { TextButton({ confirm = false; vm.deleteAccountData() }) { Text(stringResource(R.string.acc_delete_yes)) } },
        dismissButton = { TextButton({ confirm = false }) { Text(stringResource(R.string.common_cancel)) } })
}

/** The owner's questions. One vote per account; the site keeps only the totals, never who chose what. */
@Composable
fun PollsSheet(vm: MainViewModel, onDismiss: () -> Unit) = OrionSheet(onDismiss) {
    val s = LocalS.current; val list = vm.polls; val inAcc = s.authRefresh.isNotEmpty()
    SheetTitle(stringResource(R.string.acc_polls), Sym.Forum, stringResource(R.string.polls_anonymous))
    when {
        list.isEmpty() && vm.pollsBusy -> Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
        list.isEmpty() -> EmptyState(Sym.Forum, stringResource(R.string.polls_none), stringResource(R.string.polls_none_desc), Modifier.navigationBarsPadding())
        else -> LazyColumn(Modifier.weight(1f, false).fillMaxWidth().navigationBarsPadding(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!inAcc) item("signin") { CtaButton(stringResource(R.string.polls_sign_in), { vm.signIn("polls") }, icon = Sym.Login, tonal = true) }
            if (s.authBlocked) item("blocked") { Text(stringResource(R.string.acc_blocked), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            items(list, key = { it.id }) { PollCard(vm, it) }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PollCard(vm: MainViewModel, p: Poll) {
    val cs = MaterialTheme.colorScheme; val ty = MaterialTheme.typography
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(cs.surfaceContainerHigh).padding(16.dp).testTag("poll:${p.id}"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(when { p.published -> R.string.polls_results; p.open -> R.string.polls_open; else -> R.string.polls_closed }), style = ty.labelMedium, color = if (p.open) cs.primary else cs.onSurfaceVariant)
        Text(p.question, style = ty.titleMedium)
        if (p.note.isNotBlank()) Text(p.note, style = ty.bodyMedium, color = cs.onSurfaceVariant)
        p.options.forEach { o ->
            when {
                p.results -> Column {
                    Row { Text(o.text, Modifier.weight(1f), style = ty.bodyMedium); Text("${Polls.percent(p, o)}%", style = ty.labelLarge, color = cs.primary) }
                    LinearProgressIndicator({ Polls.percent(p, o) / 100f }, Modifier.fillMaxWidth().padding(top = 4.dp))
                }
                p.open && !p.mine -> FilledTonalButton({ vm.vote(p, o.id) }, modifier = Modifier.fillMaxWidth().testTag("vote:${o.id}"), enabled = vm.voting == null, shapes = ButtonDefaults.shapes()) { Text(o.text) }
                else -> Text("•  ${o.text}", style = ty.bodyMedium, color = cs.onSurfaceVariant)
            }
        }
        val foot = when {
            p.results -> pluralLine(p.total)
            p.mine && p.open -> stringResource(R.string.polls_voted_wait)
            p.mine -> stringResource(R.string.polls_voted)
            p.open -> stringResource(R.string.polls_pick)
            else -> stringResource(R.string.polls_ended)
        }
        Text(foot, style = ty.labelMedium, color = cs.onSurfaceVariant)
    }
}

@Composable private fun pluralLine(total: Int) = if (total == 1) stringResource(R.string.polls_vote_1) else stringResource(R.string.polls_votes_n, total)
