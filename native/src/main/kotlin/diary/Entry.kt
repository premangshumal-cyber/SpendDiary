package diary

import android.app.DatePickerDialog
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import java.time.*

@Composable
fun Entry(s: State, vm: DiaryModel, height: Dp) {
    val d = s.form
    val date = d.date?.let(LocalDate::parse) ?: s.day
    val focus = LocalFocusManager.current
    val view = LocalView.current
    val pad = LocalSide.current
    val gutter = if (pad < 24.dp) 6.dp else 8.dp
    val compact = height <= 805.dp
    val gap = when { height <= 750.dp -> 8.dp; compact -> 10.dp; else -> 14.dp }
    var calendar by rememberSaveable { mutableStateOf(false) }
    if (calendar) {
        val context = LocalContext.current
        val secureCalendar = LocalPrivacy.current.shield
        DisposableEffect(date,s.day,secureCalendar) {
            val picker = DatePickerDialog(context,{ _,year,month,day ->
                val selected = LocalDate.of(year,month+1,day)
                if (selected <= s.day) vm.change { it.copy(date=selected.toString()) }
            },date.year,date.monthValue-1,date.dayOfMonth)
            picker.datePicker.maxDate = s.day.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()-1
            picker.setOnDismissListener { calendar=false }
            if (secureCalendar) picker.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            picker.show()
            onDispose { picker.setOnDismissListener(null); picker.dismiss() }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=pad)
        .padding(top=if (compact) 16.dp else 28.dp,bottom=if (compact) 0.dp else 20.dp),
        horizontalAlignment=Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().heightIn(min=28.dp),verticalAlignment=Alignment.CenterVertically) {
            if (s.screen == Screen.Entry && !diary.spend.BuildConfig.STANDALONE) Profile(vm)
            Fit(if (s.screen == Screen.Edit) "Edit expense" else "New expense",20,Ink,Semi,modifier=Modifier.weight(1f))
            Label(dayTitle(date,s.day,true),13,Muted,modifier=Modifier.clickable(role=Role.Button) { calendar=true })
        }
        Spacer(Modifier.height(gap))
        val input = d.input.ifEmpty { "0" }
        val amountHeight = if (compact) (height-690.dp).coerceIn(70.dp,98.dp) else 101.dp
        Box(Modifier.fillMaxWidth().heightIn(min=amountHeight),Alignment.Center) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center) {
                Label("₹",31,Muted,Medium,Modifier.alignByBaseline().padding(end=10.dp))
                BasicText(input,Modifier.alignByBaseline(),style=typeStyle(60,Medium),
                    autoSize=TextAutoSize.StepBased(16.sp,60.sp,1.sp),maxLines=1)
            }
        }
        Spacer(Modifier.height(gap))
        Column(verticalArrangement=Arrangement.spacedBy(gutter)) {
            types.keys.chunked(4).forEach { row ->
                Row(horizontalArrangement=Arrangement.spacedBy(gutter)) {
                    row.forEach { name ->
                        val selected = name == d.category
                        val color = if (selected) Paper else Ink
                        var last by remember { mutableLongStateOf(-1000L) }
                        fun choose(open: Boolean) {
                            focus.clearFocus()
                            vm.change { it.pick(name) }
                            if (open) vm.panel(Panel.Type)
                        }
                        Column(Modifier.weight(1f).heightIn(min=64.dp).clip(Corner)
                            .background(if (selected) Blue else Tile)
                            .semantics { this.selected = selected }
                            .combinedClickable(role=Role.Button,onLongClickLabel="Choose type",
                                onLongClick={ last=-1000L; choose(true) },onClick={
                                    val now = SystemClock.uptimeMillis()
                                    val twice = selected && now-last <= 300
                                    last = if (twice) -1000L else now
                                    choose(twice)
                                }),horizontalAlignment=Alignment.CenterHorizontally,
                            verticalArrangement=Arrangement.spacedBy(6.dp,Alignment.CenterVertically)) {
                            Glyph(name,color)
                            Label(name,if (pad < 24.dp) 11 else 12,color,if (selected) Medium else FontWeight.Normal,
                                align=TextAlign.Center)
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().heightIn(min=gap*2+15.dp).clickable(role=Role.Button) {
            if (d.category.isEmpty()) vm.notify("Choose a category first") else vm.panel(Panel.Type)
        },Alignment.Center) {
            Label(if (d.type.isEmpty()) "Double-tap a category to add its type" else "${d.category} › ${d.type}",
                12,Muted,align=TextAlign.Center)
        }
        Row(horizontalArrangement=Arrangement.spacedBy(gutter)) {
            payments.forEach { (name,subtitle) ->
                val selected = name == d.payment
                Column(Modifier.weight(1f).heightIn(min=56.dp).clip(Corner)
                    .border(if (selected) 2.dp else 1.dp,if (selected) Blue else Line,Corner)
                    .semantics { this.selected = selected }
                    .clickable(role=Role.Button) { vm.change { it.copy(payment=name) } }
                    .padding(start=when(pad) {12.dp->6.dp;16.dp->8.dp;else->11.dp },end=2.dp),
                    verticalArrangement=Arrangement.Center) {
                    Label(name,when(pad) {12.dp->13;16.dp->14;else->15 },if (selected) Blue else Ink,Semi)
                    Label(subtitle,if (pad < 24.dp) 11 else 12,Muted)
                }
            }
        }
        Spacer(Modifier.height(gap))
        Field(d.note,"Add a note",500,36,{ focus.clearFocus() }) { note -> vm.change { it.copy(note=note) } }
        Spacer(Modifier.height(gap))
        Column(verticalArrangement=Arrangement.spacedBy(if (height <= 750.dp) 2.dp else gutter)) {
            listOf("1","2","3","4","5","6","7","8","9",".","0","Delete").chunked(3).forEach { row ->
                Row(horizontalArrangement=Arrangement.spacedBy(gutter)) {
                    for (key in row) {
                        Box(Modifier.weight(1f).heightIn(min=46.dp).clip(Corner).clickable(role=Role.Button) {
                            focus.clearFocus()
                            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            vm.change { it.copy(input=press(it.input,key)) }
                        },Alignment.Center) {
                            if (key == "Delete") Box(Modifier.semantics { contentDescription="Delete digit" }) {
                                Glyph(key,Ink)
                            } else Label(key,22)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(gap))
        Action("Save ₹$input",enabled=!s.busy) { focus.clearFocus(); vm.save() }
        Spacer(Modifier.height(gap-4.dp))
        if (s.screen == Screen.Edit) Link("Cancel") { vm.back() }
        else Link("Summary") { vm.navigate(Screen.Summary) }
    }
}

@Composable
fun TypeSheet(d: Draft, vm: DiaryModel) {
    val choices = types.getValue(d.category)
    var selected by rememberSaveable { mutableStateOf(if (d.type in choices) d.type else "") }
    var custom by rememberSaveable { mutableStateOf(if (selected == "") d.type else "") }
    fun choose(type: String) {
        vm.change { it.copy(type=type) }
        vm.panel(null)
    }
    fun done() = choose(custom.trim().ifEmpty { selected })
    Sheet("What kind of ${d.category.lowercase()}?",{ vm.panel(null) }) {
        Spacer(Modifier.height(4.dp))
        Label("Optional",13,Muted)
        Column(Modifier.padding(vertical=16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            for (row in choices.chunked(2)) {
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    for (type in row) {
                        val active = type == selected
                        Box(Modifier.weight(1f).heightIn(min=52.dp).clip(Corner)
                            .background(if (active) Blue else Tile)
                            .semantics { this.selected=active }
                            .clickable(role=Role.Button) { selected=type; custom="" },Alignment.Center) {
                            Label(type,15,if (active) Paper else Ink,if (active) Medium else FontWeight.Normal,
                                align=TextAlign.Center)
                        }
                    }
                }
            }
        }
        Field(custom,"Or type your own",60,40,::done) { custom=it; selected="" }
        Spacer(Modifier.height(16.dp))
        Action("Done",click=::done)
        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth().heightIn(min=44.dp).clickable(role=Role.Button) { choose("") },Alignment.Center) {
            Label("Skip, keep just ${d.category}",14,Muted)
        }
    }
}
