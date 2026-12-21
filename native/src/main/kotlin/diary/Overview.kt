package diary

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
private fun Arrow(name: String, label: String, enabled: Boolean=true, click: () -> Unit) {
    Box(Modifier.size(44.dp).semantics { contentDescription=label }.clickable(
        enabled=enabled,role=Role.Button,onClick=click),Alignment.Center) {
        Glyph(name,if (enabled) Paper else Paper.copy(alpha=.52f))
    }
}

@Composable
private fun reportAmount(value: Long) = if (LocalPrivacy.current.hidden) "••••" else money(value)

@Composable
private fun Header(s: State, vm: DiaryModel, data: Summary?) {
    Column(Modifier.fillMaxWidth().background(Blue).padding(horizontal=LocalSide.current)
        .padding(top=23.dp,bottom=if (data == null) 15.dp else 24.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Arrow("Back","Back") { vm.back() }
            Spacer(Modifier.weight(1f))
            Arrow("Prev","Previous month",s.month>"1000-01") { vm.move(-1) }
            val title = YearMonth.parse(s.month).format(DateTimeFormatter.ofPattern("MMMM yyyy",Locale.UK))
            Label(title,14,Paper,modifier=Modifier.widthIn(max=142.dp),align=TextAlign.Center)
            Arrow("Next","Next month",s.month<maxOf(s.current,s.last)) { vm.move(1) }
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(44.dp).clickable(role=Role.Button,onClickLabel="Privacy and security") {
                vm.panel(Panel.Privacy)
            }.semantics { contentDescription = "Privacy and security" },Alignment.Center) {
                Label("⋯",22,Paper,Semi)
            }
        }
        if (vm.owner != null) {
            val done by vm.complete.collectAsStateWithLifecycle(null)
            if (done==null) Label("Restoring · totals may be incomplete",13,Paper)
        }
        if (data != null) {
            Spacer(Modifier.height(5.dp))
            Box(Modifier.heightIn(min=64.dp),contentAlignment=Alignment.CenterStart) {
                Fit(reportAmount(data.total),52,Paper,Medium)
            }
            Spacer(Modifier.height(16.dp))
            val colors = listOf(Paper,Color(0xffffb646),Color(0xff7fe1c2))
            Row(Modifier.fillMaxWidth().height(8.dp),horizontalArrangement=Arrangement.spacedBy(3.dp)) {
                data.methods.values.forEachIndexed { i,n ->
                    if (n > 0) Spacer(Modifier.fillMaxHeight().weight(n.toFloat()).background(colors[i]))
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth()) {
                data.methods.entries.forEachIndexed { i,(p,n) ->
                    val align = listOf(TextAlign.Start,TextAlign.Center,TextAlign.End)[i]
                    Column(Modifier.weight(1f)) {
                        Label(p,if (LocalSide.current < 24.dp) 13 else 14,colors[i],modifier=Modifier.fillMaxWidth(),align=align)
                        Fit(reportAmount(n),20,colors[i],Semi,align)
                    }
                }
            }
        }
    }
}

@Composable
private fun Record(e: Expense,s: State,vm: DiaryModel) {
    Column(Modifier.fillMaxWidth()) {
        HorizontalDivider(color=Line)
        Row(Modifier.fillMaxWidth().heightIn(min=55.dp).padding(vertical=8.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Label(e.title())
                Label(dayTitle(LocalDate.parse(e.date),s.day)+" · "+e.payment,12,Muted)
            }
            Label(reportAmount(e.paise),15,Ink,Semi,Modifier.widthIn(max=180.dp),TextAlign.End)
        }
        if (s.screen == Screen.History) {
            if (e.note.isNotEmpty()) Label(e.note,12,Muted)
            Row(Modifier.align(Alignment.End),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Link("Edit") { vm.edit(e) }
                Link("Delete") { vm.remove(e) }
            }
        }
    }
}

@Composable
fun OverviewScreen(s: State,vm: DiaryModel,excel: () -> Unit) {
    val pad = LocalSide.current
    val overview by vm.summary.collectAsStateWithLifecycle()
    val data = overview.data?.takeIf { it.month == s.month }
    key(s.screen,s.month) {
        if (s.screen == Screen.History) {
            val rows = vm.history.collectAsLazyPagingItems()
            LazyColumn(Modifier.fillMaxSize()) {
                item { Header(s,vm,null) }
                item {
                    Label("All expenses",13,Muted,modifier=Modifier.padding(horizontal=pad,vertical=18.dp))
                    if (rows.itemCount == 0 && rows.loadState.refresh is LoadState.NotLoading)
                        Label("No expenses this month",modifier=Modifier.padding(horizontal=pad))
                }
                items(rows.itemCount,key=rows.itemKey { it.id }) { i ->
                    rows[i]?.let { Box(Modifier.padding(horizontal=pad)) { Record(it,s,vm) } }
                }
                item {
                    if (rows.loadState.hasError) Link("Could not load expenses. Retry") { rows.retry() }
                    if (rows.loadState.append is LoadState.Loading) Label("Loading…")
                }
            }
        } else {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val h = maxHeight
                Column(Modifier.verticalScroll(rememberScrollState()).heightIn(min=h).fillMaxWidth(),
                    verticalArrangement=Arrangement.SpaceBetween) {
                    Column {
                        Header(s,vm,data)
                        Column(Modifier.padding(horizontal=pad).padding(top=20.dp)) {
                            when {
                                overview.failed -> Label("Storage unavailable. Reopen SpendDiary and retry.")
                                data == null -> Label("Loading…")
                                else -> {
                                    Label("Where it went",13,Muted)
                                    if (data.total == 0L) Label("No expenses this month",modifier=Modifier.padding(top=14.dp))
                                    data.ranked.forEach { (name,value) ->
                                        Row(Modifier.fillMaxWidth().padding(top=13.dp),
                                            horizontalArrangement=Arrangement.SpaceBetween) {
                                            Label(name,modifier=Modifier.weight(1f))
                                            Label(reportAmount(value),15,Ink,Semi)
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        Box(Modifier.fillMaxWidth().height(4.dp).background(Line)) {
                                            Spacer(Modifier.fillMaxHeight().fillMaxWidth(value.toFloat()/data.total.toFloat()).background(Blue))
                                        }
                                    }
                                    Row(Modifier.fillMaxWidth().padding(top=2.dp),verticalAlignment=Alignment.CenterVertically,
                                        horizontalArrangement=Arrangement.SpaceBetween) {
                                        Label("Recent",13,Muted)
                                        Link("See all") { vm.navigate(Screen.History) }
                                    }
                                    data.recent.forEach { Record(it,s,vm) }
                                }
                            }
                        }
                    }
                    Column(Modifier.padding(horizontal=pad).padding(top=12.dp,bottom=24.dp),
                        horizontalAlignment=Alignment.CenterHorizontally) {
                        Link("Backup & restore") { vm.panel(Panel.Backup) }
                        Spacer(Modifier.height(6.dp))
                        Action("Export to Excel",true,data != null && !s.busy,excel)
                        Label("Excel files are unencrypted. Save privately.",12,Muted,modifier=Modifier.padding(top=6.dp))
                    }
                }
            }
        }
    }
}
