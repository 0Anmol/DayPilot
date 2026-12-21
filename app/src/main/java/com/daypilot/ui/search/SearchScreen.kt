package com.daypilot.ui.search

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.daypilot.container
import com.daypilot.domain.DayTime
import com.daypilot.domain.DisplayStatus
import com.daypilot.domain.Priority
import com.daypilot.domain.displayStatus
import com.daypilot.ui.DPScaffold
import com.daypilot.ui.common.EmptyState
import com.daypilot.ui.common.TaskCard
import com.daypilot.ui.common.byId
import kotlinx.coroutines.flow.flowOf

@Composable
fun SearchScreen(nav: NavController) {
    val c = LocalContext.current.container
    var query by rememberSaveable { mutableStateOf("") }
    var priority by rememberSaveable { mutableStateOf<Priority?>(null) }
    var status by rememberSaveable { mutableStateOf<DisplayStatus?>(null) }
    var category by rememberSaveable { mutableStateOf<Long?>(null) }
    var byPriority by rememberSaveable { mutableStateOf(false) }
    val results by remember(query) { if (query.isBlank() && category == null) flowOf(emptyList()) else c.tasks.search(query.trim()) }.collectAsStateWithLifecycle(emptyList())
    val cats by remember { c.tasks.observeCategories() }.collectAsStateWithLifecycle(emptyList())
    val focus = remember { FocusRequester() }
    val today = DayTime.today()
    val now = DayTime.nowMinute()
    val filtered = results
        .filter { priority == null || it.priority == priority }
        .filter { category == null || it.categoryId == category }
        .filter { status == null || displayStatus(it, today, now) == status }
        .let { l -> if (byPriority) l.sortedWith(compareByDescending<com.daypilot.data.db.TaskEntity> { it.priority.weight }.thenByDescending { it.epochDay }) else l }

    DPScaffold("Search tasks", onBack = { nav.popBackStack() }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focus),
                placeholder = { Text("Title, description or notes") }, singleLine = true,
                leadingIcon = { Icon(Icons.Outlined.Search, null) }, shape = RoundedCornerShape(16.dp),
            )
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(byPriority, { byPriority = !byPriority }, { Text("Sort by priority") })
                Priority.entries.forEach { p -> FilterChip(priority == p, { priority = if (priority == p) null else p }, { Text(p.label) }) }
                DisplayStatus.entries.forEach { st -> FilterChip(status == st, { status = if (status == st) null else st }, { Text(st.label) }) }
                cats.forEach { cat -> FilterChip(category == cat.id, { category = if (category == cat.id) null else cat.id }, { Text("${cat.emoji} ${cat.name}") }) }
            }
            LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (query.isBlank()) item { EmptyState("🔎", "Search your tasks", "Find anything you've planned, past or future.") }
                else if (filtered.isEmpty()) item { Text("No matching tasks", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(filtered, key = { it.id }) { t ->
                    TaskCard(t, cats.byId(t.categoryId), displayStatus(t, today, now), showDate = true, onClick = { nav.navigate("editor?taskId=${t.id}") }, onToggleComplete = null)
                }
            }
        }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}
