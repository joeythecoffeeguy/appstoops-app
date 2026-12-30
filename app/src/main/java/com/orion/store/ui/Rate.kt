package com.orion.store.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.orion.store.R
import com.orion.store.data.AppItem

/**
 * "Rate this app" on the page of an installed AppStoops app: five stars, a tap sends them, tapping again changes them.
 * [mine] is the stars this phone gave (0 for none), read from the observed settings by the caller.
 */
@Composable
fun RateSection(vm: MainViewModel, app: AppItem, mine: Int) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        SectionTitle(stringResource(R.string.rate_this_app), Modifier.padding(top = 20.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.Start, verticalAlignment = Alignment.CenterVertically) {
            for (i in 1..5) IconButton({ vm.rate(app, i) }, Modifier.testTag("rate:$i")) {
                Icon(if (i <= mine) Sym.StarFilled else Sym.Star, stringResource(R.string.rate_stars_n, i), Modifier.size(32.dp), tint = if (i <= mine) cs.tertiary else cs.outline)
            }
        }
        Text(stringResource(if (mine > 0) R.string.rate_yours else R.string.rate_hint), Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
    }
}
