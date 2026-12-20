@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package com.candlr.android

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.candlr.core.CakeStack

/** Who made the app, under which license, and where to report problems. Five quick taps on the version open the game. */
@Composable fun AboutPage(openGame: ()->Unit) {
    val context=LocalContext.current
    val web=LocalUriHandler.current
    val version=remember { runCatching { context.packageManager.getPackageInfo(context.packageName,0).versionName }.getOrNull().orEmpty() }
    var taps by remember { mutableIntStateOf(0) }
    var lastTap by remember { mutableLongStateOf(0L) }
    Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Image(painterResource(R.drawable.candlr_symbol),null,Modifier.height(72.dp))
        Text("Candlr",Modifier.padding(top=8.dp),style=MaterialTheme.typography.headlineMedium,fontWeight=androidx.compose.ui.text.font.FontWeight.Bold)
        Text("Never miss the dates that matter.",color=MaterialTheme.colorScheme.onSurfaceVariant,textAlign=TextAlign.Center)
    }
    Panel {
        // The version answers a tap like a button, but nothing hints at it beforehand.
        Box(Modifier.clickable {
            val now=SystemClock.elapsedRealtime()
            taps=if(now-lastTap<1000) taps+1 else 1
            lastTap=now
            if(taps==5) { taps=0; openGame() }
        }) { PanelRow("Version",detail=version) }
    }
    fun link(label: String, address: String, detail: String?=null) = @Composable { PanelRow(label,R.drawable.ic_link,detail) { runCatching { web.openUri(address) } } }
    Panel {
        link("Project page","https://github.com/ellite/candlr","Source code and server")()
        link("Report an issue","https://github.com/ellite/candlr/issues")()
        link("License","https://www.gnu.org/licenses/gpl-3.0.en.html","GNU GPL version 3")()
        link("Author","https://henrique.pt/")()
    }
    Panel {
        link("Material Symbols","https://fonts.google.com/icons","Icons, Apache 2.0")()
        link("Markwon","https://github.com/noties/Markwon","Markdown rendering, Apache 2.0")()
    }
    Panel {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("Enjoying Candlr? Rate it on the Play Store so others can find it.",style=MaterialTheme.typography.bodyLarge)
            FilledTonalButton(onClick={ runCatching { web.openUri("https://play.google.com/store/apps/details?id=${context.packageName}") } },
                modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)) { Text("Rate on Google Play") }
        }
    }
    Text("Candlr is free software, built without tracking or ads. Your dates stay on your device or on the server you choose.",
        Modifier.padding(horizontal=8.dp),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
}

/** The easter egg: stack the cake as high as you can. */
@Composable fun CakeStackGame(modifier: Modifier=Modifier) {
    val view=LocalView.current
    DisposableEffect(view) { view.keepScreenOn=true; onDispose { view.keepScreenOn=false } }
    val game=remember { CakeStack() }
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(game) {
        var last=withFrameNanos { it }
        while(true) withFrameNanos { now ->
            // A long pause, such as another app on top, is not played through.
            game.advance(((now-last)/1e9f).coerceAtMost(1f/30)); last=now; frame=now
        }
    }
    val c=MaterialTheme.colorScheme
    val coral=Color(0xFFC5545C); val coralSoft=Color(0xFFDD7B73); val blush=Color(0xFFFFDAD6); val amber=Color(0xFFFFB547); val amberDeep=Color(0xFFFF8A3D)
    val tierColors=listOf(blush,coral,Color(0xFFFFE08A),coralSoft,Color(0xFF4DB6AC))
    Column(modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        val shown=frame.let { game }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            Text(trf("Tiers {n}","n" to shown.score),style=MaterialTheme.typography.titleMedium)
            Text(trf("Best {n}","n" to shown.best),style=MaterialTheme.typography.titleMedium,color=c.onSurfaceVariant)
        }
        Surface(Modifier.fillMaxWidth().weight(1f),shape=MaterialTheme.shapes.extraLarge,color=c.surfaceContainer) {
            Box(Modifier.fillMaxSize().pointerInput(game) { detectTapGestures { game.tap() } }) {
                Canvas(Modifier.fillMaxSize()) {
                    frame // Redrawn every frame.
                    val unit=size.width/CakeStack.WIDTH
                    val rows=size.height/unit
                    val th=CakeStack.TIER_HEIGHT
                    // The view climbs once the cake gets tall.
                    val climb=maxOf(0f,(game.tiers.size+2)*th-rows*0.6f)
                    fun top(index: Int)=(rows-6f-(index+1)*th+climb)*unit
                    fun block(index: Int,left: Float,width: Float,color: Color,dy: Float=0f,alpha: Float=1f) =
                        drawRoundRect(color.copy(alpha=alpha),Offset(left*unit,top(index)+dy),Size(width*unit,th*unit-2f),CornerRadius(unit*1.5f))
                    drawRoundRect(c.surfaceContainerHighest,Offset(4f*unit,(rows-6f+climb)*unit),Size((CakeStack.WIDTH-8f)*unit,2.5f*unit),CornerRadius(unit))
                    game.tiers.forEachIndexed { i,t -> block(i,t.left,t.width,tierColors[i%tierColors.size]) }
                    if(game.phase==CakeStack.Phase.PLAYING) block(game.tiers.size,game.x,game.sliding,tierColors[game.tiers.size%tierColors.size])
                    game.cut?.let { cut ->
                        val t=game.cutTime
                        block(game.tiers.size-(if(game.phase==CakeStack.Phase.OVER) 0 else 1),cut.left,cut.width,coral,dy=(t*t*60f)*unit,alpha=(1f-t*1.2f).coerceIn(0f,1f))
                    }
                    // A candle goes on once the cake is finished.
                    if(game.phase==CakeStack.Phase.OVER) {
                        val t=game.tiers.last(); val cx=(t.left+t.width/2)*unit; val y=top(game.tiers.size-1)
                        val flick=(kotlin.math.sin(frame/1.2e8)*0.5+0.5).toFloat()
                        drawRoundRect(coralSoft,Offset(cx-1.5f*unit,y-9f*unit),Size(3f*unit,9f*unit),CornerRadius(unit))
                        val h=(6f+flick*2f)*unit
                        drawCircle(amber.copy(alpha=0.25f),radius=(8f+flick*1.5f)*unit,center=Offset(cx,y-9f*unit-h*0.5f))
                        drawPath(Path().apply { moveTo(cx,y-9f*unit); cubicTo(cx+3f*unit,y-9f*unit-h*0.4f,cx+1.5f*unit,y-9f*unit-h*0.8f,cx,y-9f*unit-h-2f*unit); cubicTo(cx-1.5f*unit,y-9f*unit-h*0.8f,cx-3f*unit,y-9f*unit-h*0.4f,cx,y-9f*unit); close() },amberDeep)
                    }
                }
                val message=when(shown.phase) {
                    CakeStack.Phase.READY->"Tap to drop each tier.\nStack the cake as high as you can."
                    CakeStack.Phase.OVER->trf("{n} tiers. Make a wish!\nTap to bake again.","n" to shown.score)
                    CakeStack.Phase.PLAYING->if(shown.perfect) "Perfect!" else null
                }
                message?.let { Text(it,Modifier.align(if(shown.phase==CakeStack.Phase.PLAYING) Alignment.TopCenter else Alignment.Center).padding(24.dp),style=MaterialTheme.typography.titleMedium,textAlign=TextAlign.Center) }
            }
        }
    }
}
