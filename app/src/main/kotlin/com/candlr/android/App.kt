@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package com.candlr.android

import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import kotlinx.coroutines.launch
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import com.candlr.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.time.*
import java.time.format.DateTimeFormatter

/** The app palette; the phone's own colours when [dynamic] and available. */
fun candlrScheme(context: android.content.Context, dark: Boolean, dynamic: Boolean): ColorScheme {
    return if(android.os.Build.VERSION.SDK_INT>=31 && dynamic) { if(dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context) }
        else if(dark) darkColorScheme(primary=Color(0xFFDD7B73),onPrimary=Color(0xFF18181B),primaryContainer=Color(0xFF3D2928),onPrimaryContainer=Color(0xFFF4C7C2),secondary=Color(0xFFA1A1AA),onSecondary=Color(0xFF18181B),secondaryContainer=Color(0xFF3F3F46),onSecondaryContainer=Color(0xFFF4F4F5),tertiary=Color(0xFFDD7B73),onTertiary=Color(0xFF18181B),tertiaryContainer=Color(0xFF3D2928),onTertiaryContainer=Color(0xFFF4C7C2),background=Color(0xFF0F0E0D),onBackground=Color(0xFFF4F4F5),surface=Color(0xFF0F0E0D),onSurface=Color(0xFFF4F4F5),onSurfaceVariant=Color(0xFFA1A1AA),surfaceContainerLowest=Color(0xFF0A0908),surfaceContainerLow=Color(0xFF161514),surfaceContainer=Color(0xFF1C1B1A),surfaceContainerHigh=Color(0xFF262524),surfaceContainerHighest=Color(0xFF312F2E),outline=Color(0xFF71717A),outlineVariant=Color(0xFF3F3F46))
        else lightColorScheme(primary=Color(0xFFC5545C),onPrimary=Color.White,primaryContainer=Color(0xFFF6E1E0),onPrimaryContainer=Color(0xFF7A2A30),secondary=Color(0xFF52525B),onSecondary=Color.White,secondaryContainer=Color(0xFFE7E5E4),onSecondaryContainer=Color(0xFF18181B),tertiary=Color(0xFFC5545C),onTertiary=Color.White,tertiaryContainer=Color(0xFFF6E1E0),onTertiaryContainer=Color(0xFF7A2A30),background=Color(0xFFFAFAF9),onBackground=Color(0xFF18181B),surface=Color(0xFFFAFAF9),onSurface=Color(0xFF18181B),onSurfaceVariant=Color(0xFF52525B),surfaceContainerLowest=Color.White,surfaceContainerLow=Color(0xFFF5F5F4),surfaceContainer=Color(0xFFF1F0EE),surfaceContainerHigh=Color(0xFFEBEAE8),surfaceContainerHighest=Color(0xFFE4E2E0),outline=Color(0xFF78716C),outlineVariant=Color(0xFFD6D3D1))
}

@Composable fun CandlrApp(model: AppModel) {
    val context=LocalContext.current
    val dark=when(model.theme) { "Dark"->true; "Light"->false; else->isSystemInDarkTheme() }
    val colors=candlrScheme(context,dark,model.dynamicColor)
    val widthDp=androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    val rail=widthDp>=600; val twoPane=widthDp>=720
    // The card open in the side pane belongs to that screen only.
    LaunchedEffect(model.route) { if(twoPane && model.route !in listOf("Dashboard","Events")) model.detail=null }
    DisposableEffect(dark) {
        val activity=context as? android.app.Activity
        activity?.let {androidx.core.view.WindowInsetsControllerCompat(it.window,it.window.decorView).apply {isAppearanceLightStatusBars=!dark;isAppearanceLightNavigationBars=!dark}}
        onDispose {}
    }
    MaterialExpressiveTheme(colorScheme=colors,motionScheme=MotionScheme.expressive()) {
        Surface(Modifier.fillMaxSize()) {
            if(model.setup) Onboarding(model) { url -> CustomTabsIntent.Builder().build().launchUrl(context,Uri.parse(url)) }
            else if(!model.ready) Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) { LoadingIndicator() }
            else Scaffold(
                topBar={ TopBar(model) },
                bottomBar={ if(!rail && model.editing==null && !(model.route=="Settings" && model.settingsPage.isNotEmpty())) NavigationBar { listOf("Dashboard","Events","Calendar","Settings").forEachIndexed { index,route ->
                    NavigationBarItem(selected=model.route==route,onClick={ model.route=route; model.settingsPage="" },colors=NavigationBarItemDefaults.colors(selectedIconColor=MaterialTheme.colorScheme.onTertiaryContainer,selectedTextColor=MaterialTheme.colorScheme.tertiary,indicatorColor=MaterialTheme.colorScheme.tertiaryContainer),icon={Icon(painterResource(listOf(R.drawable.ic_dashboard,R.drawable.ic_grid,R.drawable.ic_calendar,R.drawable.ic_settings)[index]),route)},label={ Text(route) })
                } } },
                floatingActionButton={ if(model.editing==null && model.route in listOf("Dashboard","Events") && model.snapshot.people.isNotEmpty()) FloatingActionButton(onClick={ model.newCard() },containerColor=MaterialTheme.colorScheme.tertiary,contentColor=MaterialTheme.colorScheme.onTertiary) {Icon(painterResource(R.drawable.ic_add),tr("Add card"))} }
            ) { padding ->
                Row(Modifier.padding(padding).fillMaxSize()) {
                if(rail && model.editing==null) Rail(model)
                Column(Modifier.weight(1f).fillMaxSize()) {
                    if(model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if(model.offline) Surface(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=4.dp),shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.secondaryContainer) {
                        Column(Modifier.padding(horizontal=16.dp,vertical=12.dp)) {
                            Text("You're offline",style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.onSecondaryContainer)
                            Text("Showing your last saved data. Changes can't be saved until you reconnect. Pull down to refresh.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSecondaryContainer)
                        }
                    }
                    val editing=model.editing
                    if(editing!=null) Editor(model,editing)
                    else when(model.route) {
                        "Dashboard"->ListDetail(model,twoPane) { RefreshBox(model,Modifier.fillMaxSize()) { Dashboard(model) } }
                        "Events"->ListDetail(model,twoPane) { RefreshBox(model,Modifier.fillMaxSize()) { Events(model) } }
                        "Calendar"->RefreshBox(model,Modifier.fillMaxSize()) { CalendarPage(model) }
                        else->Settings(model)
                    }
                }
                }
            }
            model.error?.let { message -> AlertDialog(onDismissRequest={ model.error=null },title={ Text("Candlr") },text={ Text(message) },confirmButton={ Button(onClick={model.error=null}) { Text("OK") } }) }
            if(model.detail!=null && model.editing==null && !(twoPane && model.route in listOf("Dashboard","Events"))) Detail(model,model.detail!!)
            if(model.shareOpen) ShareSheet(model) { model.shareOpen=false }
            if(model.feedOpen) FeedSheet(model) { model.feedOpen=false }
        }
    }
}

private val destinations=listOf("Dashboard" to R.drawable.ic_dashboard,"Events" to R.drawable.ic_grid,"Calendar" to R.drawable.ic_calendar,"Settings" to R.drawable.ic_settings)

@Composable private fun Rail(model: AppModel) {
    NavigationRail(containerColor=MaterialTheme.colorScheme.background) {
        Spacer(Modifier.weight(1f))
        destinations.forEach { (route,icon) ->
            NavigationRailItem(selected=model.route==route,onClick={ model.route=route; model.settingsPage="" },
                colors=NavigationRailItemDefaults.colors(selectedIconColor=MaterialTheme.colorScheme.onTertiaryContainer,selectedTextColor=MaterialTheme.colorScheme.tertiary,indicatorColor=MaterialTheme.colorScheme.tertiaryContainer),
                icon={ Icon(painterResource(icon),route) },label={ Text(route) })
        }
        Spacer(Modifier.weight(1f))
    }
}

/** A list on the left and the open card on the right, when the window is wide enough. */
@Composable private fun ListDetail(model: AppModel, twoPane: Boolean, list: @Composable ()->Unit) {
    if(!twoPane) { list(); return }
    Row(Modifier.fillMaxSize()) {
        Box(Modifier.weight(0.45f).fillMaxHeight()) { list() }
        VerticalDivider(color=MaterialTheme.colorScheme.outlineVariant)
        Box(Modifier.weight(0.55f).fillMaxHeight()) {
            val shown=model.detail
            if(shown!=null) Detail(model,shown,pane=true)
            else Column(Modifier.fillMaxSize().padding(32.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                Icon(painterResource(R.drawable.ic_grid),null,Modifier.size(48.dp),tint=MaterialTheme.colorScheme.outline)
                Spacer(Modifier.height(12.dp))
                Text("Select a card to see its dates",style=MaterialTheme.typography.bodyLarge,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// State retained across recompositions. Forms remain on screen after errors.
@Composable private fun <T> rememberSave(init: ()->MutableState<T>): MutableState<T> = remember { init() }

@Composable private fun PersonRow(model: AppModel, person: Person, subtitle: String, click: ()->Unit, selected: Boolean=false, current: Boolean=false) {
    Surface(onClick=click,color=if(selected || current) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,shape=RoundedCornerShape(20.dp),modifier=Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
            Surface(color=MaterialTheme.colorScheme.primaryContainer,shape=RoundedCornerShape(16.dp)) {
                if(selected) Box(Modifier.size(48.dp),contentAlignment=Alignment.Center) {Text("✓")} else Avatar(model,person,Modifier.size(48.dp))
            }
            Column(Modifier.weight(1f)) { Text(person.name,style=MaterialTheme.typography.titleMedium); Text(subtitle,style=MaterialTheme.typography.bodySmall) }
            if(person.events.any { it.notify }) Icon(painterResource(R.drawable.ic_notifications),trf("Reminders on for {n} of {total} dates","n" to person.events.count {it.notify},"total" to person.events.size),modifier=Modifier.size(20.dp))
        }
    }
}

@Composable private fun Dashboard(model: AppModel) {
    val entries=model.snapshot.people.flatMap { p -> p.events.map { e -> Triple(p,e,e.days(model.today)) } }.sortedWith(compareBy<Triple<Person,Event,Int>> {it.third}.thenBy {it.first.name.lowercase()}.thenBy {it.second.id})
    val today=entries.filter { it.third==0 }
    val lastWeek=entries.filter {Calendar.daysSince(it.second,model.today) in 1..7}.sortedBy {Calendar.daysSince(it.second,model.today)}
    val upcoming=listOf("Next 7 days" to entries.filter { it.third in 1..7 },"Later" to entries.filter { it.third in 8..30 }).filter { it.second.isNotEmpty() }
    val nextUp=if(upcoming.isEmpty()) entries.firstOrNull {it.third>30}?.let {next->entries.filter {it.third==next.third}}.orEmpty() else emptyList()
    fun future(t: Triple<Person,Event,Int>) = "${t.second.type.name} · ${daysAhead(t.third)}${milestoneMarked(t.second,t.second.next(model.today)).let { if(it.isBlank()) "" else " · "+it }}"
    fun past(t: Triple<Person,Event,Int>): String { val n=Calendar.daysSince(t.second,model.today); return "${t.second.type.name} · ${daysAgo(n)}${milestoneMarked(t.second,Calendar.previous(t.second,model.today)!!).let { if(it.isBlank()) "" else " · "+it }}" }
    @Composable fun Note(text: String) { Surface(Modifier.fillMaxWidth(),shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceContainer) { Text(text,Modifier.padding(20.dp),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant) } }
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp,8.dp,16.dp,90.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        if(model.connected && model.incomingCount>0) item { ShareBanner(model) }
        if(entries.isEmpty()) { item { EmptyState("Your calendar starts here","Add a card with a birthday, anniversary or any date worth celebrating.","Add your first card") { model.newCard() } }; return@LazyColumn }
        item { Text("Today",Modifier.padding(top=24.dp,bottom=2.dp),style=MaterialTheme.typography.titleLarge.copy(fontSize=20.sp)) }
        if(today.isEmpty()) item { Note("No events today.") }
        else items(today) { t -> PersonRow(model,t.first,future(t),{ model.detail=t.first },current=model.detail?.id==t.first.id) }
        item { Text("Last 7 days",Modifier.padding(top=16.dp,bottom=2.dp),style=MaterialTheme.typography.titleLarge.copy(fontSize=20.sp)) }
        if(lastWeek.isEmpty()) item { Note("No events in the last 7 days.") }
        else items(lastWeek) { t -> PersonRow(model,t.first,past(t),{ model.detail=t.first },current=model.detail?.id==t.first.id) }
        item {
            Row(Modifier.fillMaxWidth().padding(top=16.dp),verticalAlignment=Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text("Upcoming",style=MaterialTheme.typography.titleLarge.copy(fontSize=20.sp))
                    Text("Over the next 30 days",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick={ model.route="Events" }) { Text("View all events") }
            }
        }
        if(upcoming.isEmpty()) item {
            if(model.snapshot.people.isEmpty()) EmptyState("Your calendar starts here","No dates yet. Add the first one to get started.","Add your first card") { model.newCard() }
            else Note("No events in the next 30 days.")
        }
        else upcoming.forEach { (name,list) ->
            item { Text(name,Modifier.padding(top=6.dp),style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
            items(list) { t -> PersonRow(model,t.first,future(t),{ model.detail=t.first },current=model.detail?.id==t.first.id) }
        }
        if(nextUp.isNotEmpty()) {
            item { Text("Next up",Modifier.padding(top=16.dp,bottom=2.dp),style=MaterialTheme.typography.titleLarge.copy(fontSize=20.sp)) }
            items(nextUp) { t -> PersonRow(model,t.first,future(t),{ model.detail=t.first },current=model.detail?.id==t.first.id) }
        }
    }
}
@Composable private fun Empty(title: String, text: String) { Column(Modifier.fillMaxWidth().padding(vertical=40.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) { Text(title,style=MaterialTheme.typography.titleLarge); Text(text) } }

private fun dueText(days: Int) = daysAhead(days)

@Composable private fun TopBar(model: AppModel) {
    val onEvents=model.route=="Events" && model.editing==null
    val onCalendar=model.route=="Calendar" && model.editing==null
    val subPage=model.route=="Settings" && model.settingsPage.isNotEmpty() && model.editing==null && androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp<720
    val focus=remember { androidx.compose.ui.focus.FocusRequester() }
    TopAppBar(
        colors=TopAppBarDefaults.topAppBarColors(containerColor=MaterialTheme.colorScheme.background,scrolledContainerColor=MaterialTheme.colorScheme.background),
        title={
            if(model.editing!=null) Text(if(model.editing?.id==0) "Add card" else "Edit card")
            else if(subPage) Text(model.settingsPage)
            else if(onEvents && model.searchOpen) {
                SoftField(model.query,{model.query=it},Modifier.fillMaxWidth().focusRequester(focus),placeholder={Text("Search events",style=MaterialTheme.typography.bodyMedium)},textStyle=MaterialTheme.typography.bodyMedium,singleLine=true)
                LaunchedEffect(Unit) { focus.requestFocus() }
            } else HeaderLogo()
        },
        navigationIcon={ if(subPage) IconButton(onClick={model.settingsPage=""}) { Icon(painterResource(R.drawable.ic_back),tr("Back to settings")) } },
        actions={
            if(onCalendar && model.connected) {
                IconButton(onClick={model.shareOpen=true}) { Icon(painterResource(R.drawable.ic_link),tr("Share calendar")) }
                IconButton(onClick={model.feedOpen=true}) { Icon(painterResource(R.drawable.ic_rss),tr("Subscribe to calendar")) }
            }
            if(onEvents) {
                if(model.searchOpen) IconButton(onClick={model.closeSearch()}) { Icon(painterResource(R.drawable.ic_close),tr("Close search")) }
                else {
                    IconButton(onClick={model.searchOpen=true}) { Icon(painterResource(R.drawable.ic_search),tr("Search")) }
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick={menu=true}) { Icon(painterResource(R.drawable.ic_sort),tr("Sort")) }
                        DropdownMenu(menu,{menu=false},shape=MaterialTheme.shapes.large) {
                            listOf("Upcoming","A–Z").forEach { option ->
                                DropdownMenuItem(text={Text(option)},onClick={model.sort=option;menu=false},leadingIcon={ if(model.sort==option) Icon(painterResource(R.drawable.ic_done),null) else Spacer(Modifier.size(24.dp)) })
                            }
                        }
                    }
                    IconButton(onClick={model.changeGrid(!model.gridView)}) { Icon(painterResource(if(model.gridView) R.drawable.ic_view_list else R.drawable.ic_grid),if(model.gridView) "List view" else "Grid view") }
                    IconToggleButton(checked=model.select,onCheckedChange={model.select=it;model.selected=emptySet()},colors=IconButtonDefaults.iconToggleButtonColors(checkedContainerColor=MaterialTheme.colorScheme.primary,checkedContentColor=MaterialTheme.colorScheme.onPrimary)) { Icon(painterResource(R.drawable.ic_check),tr("Select cards")) }
                }
            }
        })
}

@Composable private fun PersonCard(model: AppModel, person: Person, selectMode: Boolean, selected: Boolean, current: Boolean=false, click: ()->Unit) {
    val soonest=person.events.minByOrNull { it.days(model.today) }
    val milestone=soonest?.let { milestoneMarked(it,it.next(model.today)) }.orEmpty()
    Surface(onClick=click,color=if(selected || current) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,shape=MaterialTheme.shapes.large,modifier=Modifier.fillMaxWidth()) {
        Box {
            Column(Modifier.fillMaxWidth().padding(16.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Surface(color=MaterialTheme.colorScheme.surfaceContainerHighest,shape=androidx.compose.foundation.shape.CircleShape) { Avatar(model,person,Modifier.size(64.dp)) }
                Text(person.name,style=MaterialTheme.typography.titleSmall,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(if(soonest!=null) "${soonest.type.name} · ${dueText(soonest.days(model.today))}" else "No dates",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                if(milestone.isNotBlank()) Text(milestone,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if(selectMode) Icon(painterResource(if(selected) R.drawable.ic_done else R.drawable.ic_check),null,Modifier.align(Alignment.TopStart).padding(10.dp).size(20.dp),tint=if(selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.outline)
            if(person.events.any { it.notify }) Icon(painterResource(R.drawable.ic_notifications),tr("Reminders on"),Modifier.align(Alignment.TopEnd).padding(10.dp).size(18.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable private fun Events(model: AppModel) {
    var deleting by remember { mutableStateOf(false) }; var changing by remember { mutableStateOf(false) }
    val visible=model.snapshot.people.filter { it.name.contains(model.query.trim(),true) }.let { list -> if(model.sort=="A–Z") list.sortedBy { it.name.lowercase() } else list.sortedBy { it.events.minOfOrNull { e -> e.days(model.today) } ?: Int.MAX_VALUE } }
    LaunchedEffect(model.query,model.snapshot) { model.selected=model.selected.intersect(visible.map { it.id }.toSet()) }
    val open: (Person)->Unit={ p -> if(model.select) model.selected=if(p.id in model.selected) model.selected-p.id else model.selected+p.id else model.detail=p }
    Column(Modifier.padding(horizontal=16.dp)) {
        if(model.select) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical=8.dp),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
                AssistChip(onClick={model.selected=if(model.selected.size==visible.size) emptySet() else visible.map { it.id }.toSet()},label={Text(if(model.selected.size==visible.size) "Clear" else "Select all")})
                AssistChip(onClick={changing=true},enabled=model.selected.isNotEmpty(),label={Text("Change type")})
                AssistChip(onClick={model.bulk(model.selected,notify=true) { model.selected=emptySet(); model.select=false }},enabled=model.selected.isNotEmpty() && !model.busy,label={Text("Reminders on")})
                AssistChip(onClick={model.bulk(model.selected,notify=false) { model.selected=emptySet(); model.select=false }},enabled=model.selected.isNotEmpty() && !model.busy,label={Text("Reminders off")})
                AssistChip(onClick={deleting=true},enabled=model.selected.isNotEmpty(),label={Text("Delete",color=MaterialTheme.colorScheme.error)})
            }
            Text(trf("{n} selected","n" to model.selected.size),style=MaterialTheme.typography.labelLarge)
        }
        val empty: @Composable ()->Unit={ if(model.snapshot.people.isEmpty()) EmptyState("Nothing to celebrate yet","Add a card with a birthday, anniversary or any date worth celebrating.","Add your first card") { model.newCard() } else Empty("No events found","Try a different search.") }
        if(model.gridView) {
            androidx.compose.foundation.lazy.grid.LazyVerticalGrid(androidx.compose.foundation.lazy.grid.GridCells.Adaptive(156.dp),contentPadding=PaddingValues(top=8.dp,bottom=90.dp),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                if(visible.isEmpty()) item(span={androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan)}) { empty() }
                gridItems(visible,key={it.id}) { p -> PersonCard(model,p,model.select,p.id in model.selected,model.detail?.id==p.id) { open(p) } }
            }
        } else {
            LazyColumn(contentPadding=PaddingValues(top=8.dp,bottom=90.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                if(visible.isEmpty()) item { empty() }
                items(visible,key={it.id}) { p ->
                    val next=p.events.minByOrNull { it.days(model.today) }
                    PersonRow(model,p,next?.let { "${it.type.name} · ${it.next(model.today).format(DateTimeFormatter.ofPattern("d MMM"))}" } ?: "No dates",{ open(p) },p.id in model.selected,model.detail?.id==p.id)
                }
            }
        }
    }
    if(deleting) Confirm(trf("Delete {n} cards?","n" to model.selected.size),"All dates and photos on these cards will be removed.",{deleting=false}) { model.delete(model.selected) { model.selected=emptySet(); model.select=false }; deleting=false }
    if(changing) {
        var from by remember { mutableStateOf(model.snapshot.types.firstOrNull()?.id) }; var to by remember { mutableStateOf(model.snapshot.types.lastOrNull()?.id) }
        AlertDialog(onDismissRequest={changing=false},title={Text("Change type")},text={ Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("Change matching dates on the selected cards. Other date types stay as they are.")
            TypeChoice(from,model.snapshot.types,"From") {from=it}; TypeChoice(to,model.snapshot.types,"To") {to=it}
        } },confirmButton={Button(onClick={ model.bulk(model.selected,from=from,to=to) { model.selected=emptySet(); model.select=false }; changing=false },enabled=from!=null && to!=null && from!=to) {Text("Save")} },dismissButton={TextButton(onClick={changing=false}) {Text("Cancel")} })
    }
}

@Composable private fun CalendarPage(model: AppModel) {
    val locale=androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    var month by remember { mutableStateOf(YearMonth.from(model.today)) }
    var selected by remember { mutableStateOf<LocalDate?>(model.today) }
    val colors=MaterialTheme.colorScheme
    // Every date in the month, by day, so cells and lists share one pass.
    val byDay=remember(month,model.snapshot,model.today) {
        (1..month.lengthOfMonth()).associate { n -> val d=month.atDay(n); d to model.snapshot.people.flatMap { p -> p.events.filter { Calendar.occurs(it,d) }.map { p to it } } }
    }
    val current=month==YearMonth.from(model.today)
    fun show(target: YearMonth) { month=target; selected=if(target==YearMonth.from(model.today)) model.today else null }
    val wide=androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp>=720
    // Swipe left for the next month, right for the previous one, like the arrows.
    val swipe=Modifier.pointerInput(month) {
        var travelled=0f
        detectHorizontalDragGestures(onDragStart={ travelled=0f },onDragCancel={ travelled=0f },
            onDragEnd={ if(travelled<-120f) show(month.plusMonths(1)) else if(travelled>120f) show(month.minusMonths(1)); travelled=0f }) { _,amount -> travelled+=amount }
    }
    val gridPart: @Composable ColumnScope.()->Unit = {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text(month.format(DateTimeFormatter.ofPattern("LLLL yyyy",locale)).replaceFirstChar { it.titlecase(locale) },Modifier.weight(1f),style=MaterialTheme.typography.titleLargeEmphasized)
            if(!current) TextButton(onClick={show(YearMonth.from(model.today))}) {Text("Today")}
            IconButton(onClick={show(month.minusMonths(1))}) {Icon(painterResource(R.drawable.ic_chevron_right),tr("Previous month"),Modifier.rotate(180f))}
            IconButton(onClick={show(month.plusMonths(1))}) {Icon(painterResource(R.drawable.ic_chevron_right),tr("Next month"))}
        }
        Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Row { (0 until 7).forEach { i -> Text(java.time.DayOfWeek.MONDAY.plus(i.toLong()).getDisplayName(java.time.format.TextStyle.SHORT,locale),Modifier.weight(1f),textAlign=androidx.compose.ui.text.style.TextAlign.Center,style=MaterialTheme.typography.labelMedium,color=colors.onSurfaceVariant) } }
            val offset=month.atDay(1).dayOfWeek.value-1
            repeat((offset+month.lengthOfMonth()+6)/7) { week ->
                Row { repeat(7) { weekday ->
                    val number=week*7+weekday-offset+1
                    if(number !in 1..month.lengthOfMonth()) Spacer(Modifier.weight(1f))
                    else {
                        val date=month.atDay(number); val count=byDay[date]?.size ?: 0
                        val isSelected=date==selected; val isToday=date==model.today
                        Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp).clip(androidx.compose.foundation.shape.CircleShape)
                            .background(if(isSelected) colors.tertiary else Color.Transparent)
                            .then(if(isToday) Modifier.border(2.dp,colors.tertiary,androidx.compose.foundation.shape.CircleShape) else Modifier)
                            .clickable(role=androidx.compose.ui.semantics.Role.Button) { selected=date }
                            .semantics { contentDescription="${date.format(DateTimeFormatter.ofPattern("d MMMM",locale))}, ${if(count==1) tr("1 date") else trf("{n} dates","n" to count)}" },contentAlignment=Alignment.Center) {
                            Text(number.toString(),color=if(isSelected) colors.onTertiary else colors.onSurface,style=MaterialTheme.typography.bodyMedium)
                            Row(horizontalArrangement=Arrangement.spacedBy(2.dp),modifier=Modifier.align(Alignment.BottomCenter).padding(bottom=7.dp)) { repeat(minOf(count,3)) { Box(Modifier.size(5.dp).background(if(isSelected) colors.onTertiary else colors.tertiary,androidx.compose.foundation.shape.CircleShape)) } }
                        }
                    }
                } }
            }
        }
    }
    val listPart: @Composable ColumnScope.()->Unit = {
        selected?.let { day ->
            val items=byDay[day].orEmpty()
            Text(day.format(DateTimeFormatter.ofPattern("EEEE, d MMMM",locale)),Modifier.padding(top=8.dp),style=MaterialTheme.typography.titleMediumEmphasized)
            if(items.isEmpty()) Text("Nothing on this day",color=colors.onSurfaceVariant)
            else Panel { items.forEachIndexed { i,(p,e) ->
                if(i>0) HorizontalDivider(Modifier.padding(horizontal=16.dp),color=colors.outlineVariant)
                CalendarEntry(model,p,"${e.type.name}${milestoneMarked(e,day).takeIf { it.isNotBlank() }?.let { " · "+it.lowercase() } ?: ""}") { model.detail=p }
            } }
        }
        Text("This month",Modifier.padding(top=12.dp),style=MaterialTheme.typography.headlineSmallEmphasized)
        val all=byDay.entries.filter { it.value.isNotEmpty() }
        if(all.isEmpty()) Text("No dates this month",color=colors.onSurfaceVariant)
        else Panel { var first=true
            all.forEach { (date,list) -> list.forEach { (p,e) ->
                if(!first) HorizontalDivider(Modifier.padding(horizontal=16.dp),color=colors.outlineVariant); first=false
                CalendarEntry(model,p,"${e.type.name}${milestoneMarked(e,date).takeIf { it.isNotBlank() }?.let { " · "+it.lowercase() } ?: ""}",dayLabel=date) { model.detail=p }
            } }
        }
    }
    if(wide) Row(Modifier.fillMaxSize().then(swipe)) {
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(start=24.dp,end=16.dp,top=8.dp,bottom=24.dp),verticalArrangement=Arrangement.spacedBy(12.dp),content=gridPart)
        VerticalDivider(color=colors.outlineVariant)
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(start=24.dp,end=24.dp,top=8.dp,bottom=24.dp),verticalArrangement=Arrangement.spacedBy(12.dp),content=listPart)
    } else Column(Modifier.fillMaxSize().then(swipe).verticalScroll(rememberScrollState()).padding(horizontal=16.dp).padding(top=8.dp,bottom=24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) { gridPart(); listPart() }
}

@Composable private fun CalendarEntry(model: AppModel, person: Person, subtitle: String, dayLabel: LocalDate?=null, click: ()->Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick=click).heightIn(min=64.dp).padding(horizontal=16.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
        if(dayLabel!=null) Surface(color=MaterialTheme.colorScheme.surfaceContainerHighest,shape=MaterialTheme.shapes.medium) {
            Column(Modifier.width(48.dp).padding(vertical=6.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                Text(dayLabel.dayOfMonth.toString(),style=MaterialTheme.typography.titleMedium)
                Text(dayLabel.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT,androidx.compose.ui.platform.LocalConfiguration.current.locales[0]),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else Surface(color=MaterialTheme.colorScheme.surfaceContainerHighest,shape=androidx.compose.foundation.shape.CircleShape) { Avatar(model,person,Modifier.size(44.dp)) }
        Column(Modifier.weight(1f)) {
            Text(person.name,style=MaterialTheme.typography.bodyLarge,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(subtitle,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable private fun Detail(model: AppModel, shown: Person, pane: Boolean=false) {
    // Follow the stored card, so a deleted date disappears from the open sheet.
    val person=model.snapshot.people.find { it.id==shown.id } ?: shown
    var deleting by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var deletingDate by remember { mutableStateOf<Event?>(null) }
    val locale=androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val content: @Composable ()->Unit = {
        Column(Modifier.then(if(pane) Modifier.fillMaxSize() else Modifier).verticalScroll(rememberScrollState()).padding(horizontal=20.dp).padding(top=if(pane) 16.dp else 0.dp,bottom=if(pane) 96.dp else 24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Surface(color=MaterialTheme.colorScheme.surfaceContainerHighest,shape=androidx.compose.foundation.shape.CircleShape) { Avatar(model,person,Modifier.size(48.dp)) }
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text(person.name,style=MaterialTheme.typography.titleLarge,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis,modifier=Modifier.weight(1f,fill=false))
                        IconButton(onClick={model.editCard(person)}) { Icon(painterResource(R.drawable.ic_edit),tr("Edit card"),Modifier.size(20.dp)) }
                    }
                    person.address?.takeIf { it.isNotBlank() }?.let { Text(it,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
                    if(person.source!=null) Text("Synced from CardDAV",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick={model.detail=null}) { Icon(painterResource(R.drawable.ic_close),tr("Close")) }
            }
            person.events.sortedBy { it.days(model.today) }.forEach { e ->
                val occurrence=e.next(model.today)
                val milestone=milestoneMarked(e,occurrence)
                val monthName=Month.of(e.month).getDisplayName(java.time.format.TextStyle.FULL,locale)
                val date="${e.day} $monthName${if(e.yearKnown && e.year!=null) " ${e.year}" else ""}"
                Surface(color=MaterialTheme.colorScheme.surfaceContainer,shape=MaterialTheme.shapes.large,modifier=Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(start=16.dp,top=8.dp,end=4.dp,bottom=12.dp)) {
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(top=4.dp),verticalArrangement=Arrangement.spacedBy(2.dp)) {
                                Text(e.type.name,style=MaterialTheme.typography.titleSmall)
                                Text(listOfNotNull(date,milestone.takeIf { it.isNotBlank() }?.lowercase(),dueText(e.days(model.today))).joinToString(" · "),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                                    Icon(painterResource(R.drawable.ic_notifications),null,Modifier.size(14.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha=if(e.notify) 1f else 0.6f))
                                    Text(if(e.notify) "Reminders on" else "Reminders off",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha=if(e.notify) 1f else 0.7f),fontWeight=if(e.notify) FontWeight.Medium else FontWeight.Normal)
                                }
                            }
                            IconButton(onClick={model.editCard(person,person.events.indexOf(person.events.first { it.id==e.id }))}) { Icon(painterResource(R.drawable.ic_edit),tr("Edit date"),Modifier.size(20.dp)) }
                            if(person.events.size>1) IconButton(onClick={deletingDate=e}) { Icon(painterResource(R.drawable.ic_delete),tr("Delete date"),Modifier.size(20.dp)) }
                        }
                        e.notes?.takeIf { it.isNotBlank() }?.let { notes ->
                            HorizontalDivider(Modifier.padding(top=8.dp,end=12.dp,bottom=8.dp),color=MaterialTheme.colorScheme.outlineVariant)
                            Box(Modifier.padding(end=12.dp)) { Markdown(notes) }
                        }
                    }
                }
            }
            FilledTonalButton(onClick={model.editCard(person,addDate=true)},shapes=ButtonDefaults.shapes(),modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {
                Icon(painterResource(R.drawable.ic_add),null,Modifier.size(ButtonDefaults.IconSize)); Text("Add another date",Modifier.padding(start=ButtonDefaults.IconSpacing))
            }
            if(model.connected) OutlinedButton(onClick={sharing=true},shapes=ButtonDefaults.shapes(),modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {
                Icon(painterResource(R.drawable.ic_upload),null,Modifier.size(ButtonDefaults.IconSize)); Text("Share with a user",Modifier.padding(start=ButtonDefaults.IconSpacing))
            }
            HorizontalDivider(Modifier.padding(top=4.dp),color=MaterialTheme.colorScheme.outlineVariant)
            Button(onClick={deleting=true},shapes=ButtonDefaults.shapes(),colors=ButtonDefaults.buttonColors(containerColor=MaterialTheme.colorScheme.error,contentColor=MaterialTheme.colorScheme.onError),modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {
                Icon(painterResource(R.drawable.ic_delete),null,Modifier.size(ButtonDefaults.IconSize)); Text("Delete card",Modifier.padding(start=ButtonDefaults.IconSpacing))
            }
        }
    }
    if(pane) content() else ModalBottomSheet(onDismissRequest={model.detail=null},sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),containerColor=MaterialTheme.colorScheme.surface) { content() }
    if(sharing) ShareCardDialog(model,person) { sharing=false }
    if(deleting) Confirm(trf("Delete {name}?","name" to person.name),"The card, all dates and its photo will be removed.",{deleting=false}) {model.delete(setOf(person.id)); deleting=false}
    deletingDate?.let { e -> Confirm("Delete this date?","This cannot be undone.",{deletingDate=null}) { model.deleteDate(person,e.id); deletingDate=null } }
}

class EditorDraft(initial: Person, defaultDate: () -> Event) {
    var name by mutableStateOf(initial.name)
    var address by mutableStateOf(initial.address.orEmpty())
    var dates by mutableStateOf(initial.events.ifEmpty { listOf(defaultDate()) })
    var active by mutableIntStateOf(0)
        private set
    var month by mutableStateOf(dates.first().month.toString())
    var day by mutableStateOf(dates.first().day.toString())
    var year by mutableStateOf(dates.first().year?.toString().orEmpty())
    var crop by mutableStateOf<ByteArray?>(null)
    var photo by mutableStateOf<ByteArray?>(null)
    var removePhoto by mutableStateOf(false)
    var url by mutableStateOf<String?>(null)

    fun select(index: Int) {
        active = index
        val date = dates[index]
        month = date.month.toString()
        day = date.day.toString()
        year = date.year?.toString().orEmpty()
    }
}

@Composable private fun Editor(model: AppModel, initial: Person) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val state = model.editorDraft ?: EditorDraft(initial) {
        Event(type=model.snapshot.types.first(),month=model.today.monthValue,day=model.today.dayOfMonth)
    }.also { model.editorDraft = it }
    var crop by state::crop
    var photo by state::photo
    var removePhoto by state::removePhoto
    var url by state::url
    var name by state::name
    var address by state::address
    var dates by state::dates
    val active = state.active
    val e = dates.getOrNull(active)
    var month by state::month
    var day by state::day
    var year by state::year
    var imageOptions by remember { mutableStateOf(false) }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {uri->if(uri!=null) scope.launch {
        try {crop=withContext(Dispatchers.IO) {context.contentResolver.openInputStream(uri)!!.use {readLimited(it,8*1024*1024)}.also {decodePhoto(it).recycle()}}}
        catch(ex: Exception) {model.error=ex.message}
    }}
    val camera=rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) {taken->if(taken) scope.launch {
        try {crop=withContext(Dispatchers.IO) {readCameraPhoto(context)}}
        catch(ex: Exception) {model.error=ex.message}
    }}
    BackHandler(enabled=!model.busy) {model.editing=null;if(initial.id!=0) model.detail=initial}
    fun draft(): Event {
        require(e!=null) { "Add a date" }
        return e.copy(month=month.toIntOrNull() ?: 0,day=day.toIntOrNull() ?: 0,year=year.toIntOrNull(),yearKnown=year.isNotBlank()).also { it.validate() }
    }
    fun switch(index: Int) {
        try { val saved=draft(); dates=dates.mapIndexed { i,item->if(i==active) saved else item }; state.select(index) }
        catch(ex: Exception) {model.error=ex.message ?: "Check the date"}
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        SoftField(name,{name=it},label={Text("Name")},singleLine=true,modifier=Modifier.fillMaxWidth())
        SoftField(address,{address=it},label={Text("Address (optional)")},modifier=Modifier.fillMaxWidth())
        Row(verticalAlignment=Alignment.CenterVertically) {
            // The same round frame the card uses, so this is what the card will show.
            Surface(color=MaterialTheme.colorScheme.surfaceContainerHighest,shape=androidx.compose.foundation.shape.CircleShape) {
                val staged=photo
                if(staged!=null) {
                    val bitmap=remember(staged) {decodePhoto(staged,512)}
                    Image(bitmap.asImageBitmap(),"Staged photo",Modifier.size(80.dp).clip(androidx.compose.foundation.shape.CircleShape),contentScale=androidx.compose.ui.layout.ContentScale.Crop)
                    DisposableEffect(bitmap) {onDispose {bitmap.recycle()}}
                } else if(name.isBlank() && (removePhoto || initial.imageUrl==null)) Box(Modifier.size(80.dp),contentAlignment=Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_person),null,Modifier.size(40.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
                } else Avatar(model,if(!removePhoto && initial.imageUrl!=null) initial else Person(name=name),Modifier.size(80.dp).clip(androidx.compose.foundation.shape.CircleShape))
            }
            FilledTonalButton(onClick={imageOptions=true},modifier=Modifier.padding(start=16.dp),shapes=ButtonDefaults.shapes()) {
                Text(if(photo!=null || (!removePhoto && initial.imageUrl!=null)) "Change image" else "Add image")
            }
        }
        if(initial.imageUrl!=null || photo!=null) Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            TextButton(onClick={scope.launch {try {
                crop=photo ?: withContext(Dispatchers.IO) {if(model.connected) model.store!!.api!!.request(initial.imageUrl!!) else java.io.File(initial.imageUrl!!).readBytes()}
            } catch(ex: Exception) {model.error=ex.message}}}) {Text("Crop photo")}
            TextButton(onClick={photo=null;removePhoto=true}) {Text("Remove photo")}
        }
        Text("Dates",style=MaterialTheme.typography.titleMedium,modifier=Modifier.padding(top=8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) { dates.forEachIndexed { i,date -> FilterChip(selected=i==active,onClick={switch(i)},label={Text("${i+1}. ${date.type.name}")}) } }
        if(e!=null) {
            TypeChoice(e.type.id,model.snapshot.types,"Type") { id -> dates=dates.mapIndexed { i,item->if(i==active) item.copy(type=model.snapshot.types.first {it.id==id}) else item } }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                SoftField(day,{day=it},label={Text("Day")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.weight(1f))
                SoftField(month,{month=it},label={Text("Month")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.weight(1f))
                SoftField(year,{year=it},label={Text("Year (optional)")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.weight(1.6f))
            }
            SoftField(e.notes ?: "",{value->dates=dates.mapIndexed {i,item->if(i==active) item.copy(notes=value) else item}},label={Text("Notes (Markdown)")},minLines=4,modifier=Modifier.fillMaxWidth())
            Row(verticalAlignment=Alignment.CenterVertically) { Switch(e.notify,{checked->dates=dates.mapIndexed {i,item->if(i==active) item.copy(notify=checked) else item}}); Text("Reminders on",Modifier.padding(start=12.dp)) }
            if(dates.size>1) TextButton(onClick={dates=dates.filterIndexed {i,_->i!=active};state.select(0)}) {Text("Remove date",color=MaterialTheme.colorScheme.error)}
        }
        FilledTonalButton(shapes=ButtonDefaults.shapes(),onClick={try {
            val saved=draft(); dates=dates.mapIndexed {i,item->if(i==active) saved else item}+Event(type=model.snapshot.types.first(),month=model.today.monthValue,day=model.today.dayOfMonth);state.select(dates.lastIndex)
        } catch(ex:Exception) {model.error=ex.message}}) {Icon(painterResource(R.drawable.ic_add),null,Modifier.size(ButtonDefaults.IconSize));Text("Add date",Modifier.padding(start=ButtonDefaults.IconSpacing))}
        Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Button(onClick={ try {
                val saved=draft(); val person=initial.copy(name=name.trim(),address=address.trim().ifEmpty {null},events=dates.mapIndexed {i,item->if(i==active) saved else item})
                model.save(person,photo,removePhoto) {}
            } catch(ex: Exception) {model.error=ex.message ?: "Check the form"} },enabled=!model.busy,shapes=ButtonDefaults.shapes(),modifier=Modifier.weight(1f).heightIn(min=52.dp)) {Text("Save")}
            OutlinedButton(onClick={model.editing=null;if(initial.id!=0) model.detail=initial},enabled=!model.busy,shapes=ButtonDefaults.shapes(),modifier=Modifier.weight(1f).heightIn(min=52.dp)) {Text("Cancel")}
        }
    }
    if(imageOptions) ModalBottomSheet(onDismissRequest={imageOptions=false}) {
        @Composable fun option(label: String, icon: Int, click: ()->Unit) = ListItem(
            headlineContent={Text(label)},leadingContent={Icon(painterResource(icon),null)},
            colors=ListItemDefaults.colors(containerColor=Color.Transparent),
            modifier=Modifier.clickable { imageOptions=false; click() })
        Column(Modifier.padding(bottom=16.dp)) {
            option("Take photo",R.drawable.ic_camera) {
                try {camera.launch(cameraUri(context))} catch(ex: android.content.ActivityNotFoundException) {model.error="No camera app is available"}
            }
            option("Choose photo",R.drawable.ic_image) { picker.launch(arrayOf("image/*")) }
            option("From URL",R.drawable.ic_link) { url="" }
        }
    }
    crop?.let {bytes->CropPhoto(bytes,{crop=null},{photo=it;removePhoto=false;crop=null})}
    url?.let {value->AlertDialog(onDismissRequest={url=null},title={Text("Photo from URL")},text={SoftField(value,{url=it},label={Text("Image URL")})},confirmButton={Button(onClick={scope.launch {
        try {
            val bytes=withContext(Dispatchers.IO) {loadPhoto(model.store!!,value)}
            decodePhoto(bytes).recycle();crop=bytes;url=null
        } catch(ex: Exception) {model.error=ex.message}
    }}) {Text("Load photo")}},dismissButton={TextButton(onClick={url=null}) {Text("Cancel")}})}

}

@Composable fun Choice(value: String, values: List<String>, change: (String)->Unit, modifier: Modifier=Modifier, label: String?=null, labels: Map<String,String> = emptyMap()) {
    var expanded by remember {mutableStateOf(false)}
    ExposedDropdownMenuBox(expanded,{expanded=it},modifier) {
        SoftField(labels[value] ?: tr(value),{},Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),readOnly=true,singleLine=true,label=label?.let { l -> {Text(l)} },trailingIcon={ExposedDropdownMenuDefaults.TrailingIcon(expanded)})
        ExposedDropdownMenu(expanded,{expanded=false},shape=MaterialTheme.shapes.large) { values.forEach { v -> DropdownMenuItem(text={Text(labels[v] ?: v)},onClick={change(v);expanded=false}) } }
    }
}
@Composable fun TypeChoice(id: Int?, types: List<EventType>, label: String?=null, change: (Int)->Unit) { Choice(types.find {it.id==id}?.name ?: "Select type",types.map {it.name},{name->change(types.first {it.name==name}.id)},Modifier.fillMaxWidth(),label) }
@Composable fun Confirm(title: String, body: String, cancel: ()->Unit, label: String="Confirm", confirm: ()->Unit) { val danger=label!="Confirm" || listOf("Delete","Disable","Remove","Sign out device").any { title.startsWith(it) }; AlertDialog(onDismissRequest=cancel,title={Text(title)},text={Text(body)},confirmButton={Button(onClick=confirm,colors=if(danger) ButtonDefaults.buttonColors(containerColor=MaterialTheme.colorScheme.error) else ButtonDefaults.buttonColors()) {Text(label)}},dismissButton={TextButton(onClick=cancel) {Text("Cancel")}}) }
