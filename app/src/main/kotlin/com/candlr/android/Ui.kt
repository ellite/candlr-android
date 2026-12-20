@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package com.candlr.android

import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.foundation.border
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/** Filled text field with large rounded corners and no underline, shared by every form. */
@Composable fun SoftField(
    value: String, onValueChange: (String)->Unit, modifier: Modifier=Modifier, label: @Composable (()->Unit)?=null,
    placeholder: @Composable (()->Unit)?=null, singleLine: Boolean=false, minLines: Int=1, enabled: Boolean=true, readOnly: Boolean=false,
    keyboardOptions: KeyboardOptions=KeyboardOptions.Default, keyboardActions: KeyboardActions=KeyboardActions.Default,
    visualTransformation: VisualTransformation=VisualTransformation.None, trailingIcon: @Composable (()->Unit)?=null,
    container: Color=MaterialTheme.colorScheme.surfaceContainerHighest, textStyle: androidx.compose.ui.text.TextStyle=LocalTextStyle.current,
) = TextField(value,onValueChange,modifier.border(1.dp,MaterialTheme.colorScheme.outlineVariant,MaterialTheme.shapes.large),textStyle=textStyle,enabled=enabled,readOnly=readOnly,label=label,placeholder=placeholder,singleLine=singleLine,minLines=minLines,
    keyboardOptions=keyboardOptions,keyboardActions=keyboardActions,visualTransformation=visualTransformation,trailingIcon=trailingIcon,
    shape=MaterialTheme.shapes.large,
    colors=TextFieldDefaults.colors(focusedContainerColor=container,unfocusedContainerColor=container,disabledContainerColor=container,
        focusedIndicatorColor=Color.Transparent,unfocusedIndicatorColor=Color.Transparent,disabledIndicatorColor=Color.Transparent,errorIndicatorColor=Color.Transparent))

/** One surface for rows that belong together. */
@Composable fun Panel(modifier: Modifier=Modifier, content: @Composable ColumnScope.()->Unit) {
    Surface(modifier.fillMaxWidth(),shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceContainer) { Column(content=content) }
}

val LocalSettingsPage = compositionLocalOf { "" }

@Composable fun PanelRow(text: String, icon: Int?=null, detail: String?=null, key: String=text, onClick: (()->Unit)?=null) {
    val current=LocalSettingsPage.current==key
    Row(Modifier.fillMaxWidth().background(if(current) MaterialTheme.colorScheme.primaryContainer.copy(alpha=0.55f) else Color.Transparent).then(if(onClick==null) Modifier else Modifier.clickable(onClick=onClick)).heightIn(min=56.dp).padding(horizontal=16.dp,vertical=10.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)) {
        icon?.let { Icon(painterResource(it),null,tint=MaterialTheme.colorScheme.primary) }
        Column(Modifier.weight(1f)) {
            Text(text,style=MaterialTheme.typography.bodyLarge)
            detail?.let { Text(it,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if(onClick!=null) Icon(painterResource(R.drawable.ic_chevron_right),null,tint=MaterialTheme.colorScheme.outline)
    }
}

/** Pull down to fetch from the server. Standalone mode has nothing to fetch, so it is plain content. */
@Composable fun RefreshBox(model: AppModel, modifier: Modifier=Modifier, content: @Composable BoxScope.()->Unit) {
    if(!model.connected) Box(modifier,content=content)
    else PullToRefreshBox(isRefreshing=model.refreshing,onRefresh={ model.refresh() },modifier=modifier,content=content)
}

/** A friendly first-run scene: a birthday cake with a flickering flame and drifting confetti. */
@Composable fun EmptyState(title: String, body: String, action: String?=null, modifier: Modifier=Modifier, onAction: (()->Unit)?=null) {
    Column(modifier.fillMaxWidth().padding(vertical=24.dp),verticalArrangement=Arrangement.spacedBy(12.dp),horizontalAlignment=Alignment.CenterHorizontally) {
        CakeIllustration()
        Text(title,Modifier.padding(top=8.dp),style=MaterialTheme.typography.headlineMediumEmphasized,textAlign=TextAlign.Center)
        Text(body,color=MaterialTheme.colorScheme.onSurfaceVariant,textAlign=TextAlign.Center)
        if(action!=null && onAction!=null) Button(onClick=onAction,modifier=Modifier.padding(top=8.dp),shapes=ButtonDefaults.shapes()) {
            Icon(painterResource(R.drawable.ic_add),null,Modifier.size(ButtonDefaults.IconSize))
            Text(action,Modifier.padding(start=ButtonDefaults.IconSpacing))
        }
    }
}

@Composable private fun CakeIllustration() {
    val c=MaterialTheme.colorScheme
    val t=rememberInfiniteTransition(label="cake")
    val flicker by t.animateFloat(0f,1f,infiniteRepeatable(tween(900,easing=LinearEasing),RepeatMode.Reverse),label="flame")
    val bob by t.animateFloat(0f,1f,infiniteRepeatable(tween(2600,easing=FastOutSlowInEasing),RepeatMode.Reverse),label="bob")
    val fall by t.animateFloat(0f,1f,infiniteRepeatable(tween(5200,easing=LinearEasing)),label="confetti")
    val amber=Color(0xFFFFB547); val amberDeep=Color(0xFFFF8A3D); val sun=Color(0xFFFFE08A)
    val coral=Color(0xFFC5545C); val coralSoft=Color(0xFFDD7B73); val blush=Color(0xFFFFDAD6)
    val confetti=listOf(coral,amber,coralSoft,Color(0xFF4DB6AC),blush,sun)
    Canvas(Modifier.fillMaxWidth().height(200.dp)) {
        val cx=size.width/2; val base=size.height*0.9f; val unit=size.height/200f
        // Confetti: each piece falls once per cycle at its own phase and sways.
        confetti.forEachIndexed { i,color ->
            val phase=(fall+i/confetti.size.toFloat())%1f
            val x=cx+(i-2.5f)*38f*unit+sin((phase*2f+i)*PI.toFloat())*10f*unit
            val y=phase*size.height
            rotate(phase*360f*(if(i%2==0) 1 else -1),Offset(x,y)) { drawRoundRect(color.copy(alpha=1f-phase*0.7f),Offset(x-4f*unit,y-7f*unit),Size(8f*unit,14f*unit),CornerRadius(2f*unit)) }
        }
        val lift=-bob*6f*unit
        val w=120f*unit
        // Plate, two tiers, icing drips.
        drawRoundRect(c.surfaceContainerHighest,Offset(cx-w*0.8f,base-6f*unit),Size(w*1.6f,8f*unit),CornerRadius(4f*unit))
        drawRoundRect(blush,Offset(cx-w/2,base-60f*unit+lift),Size(w,54f*unit),CornerRadius(14f*unit))
        drawRoundRect(coral,Offset(cx-w*0.36f,base-100f*unit+lift),Size(w*0.72f,42f*unit),CornerRadius(12f*unit))
        val icing=Path().apply {
            moveTo(cx-w*0.36f,base-92f*unit+lift)
            val n=5; val step=w*0.72f/n
            for(k in 0 until n) { val x0=cx-w*0.36f+k*step; quadraticTo(x0+step*0.25f,base-72f*unit+lift+(k%2)*8f*unit,x0+step*0.5f,base-90f*unit+lift); quadraticTo(x0+step*0.75f,base-100f*unit+lift,x0+step,base-92f*unit+lift) }
            lineTo(cx+w*0.36f,base-100f*unit+lift); lineTo(cx-w*0.36f,base-100f*unit+lift); close()
        }
        clipPath(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(Offset(cx-w*0.36f,base-100f*unit+lift).x,base-100f*unit+lift,cx+w*0.36f,base-58f*unit+lift,CornerRadius(12f*unit))) }) { drawPath(icing,Color.White.copy(alpha=0.92f)) }
        // Candle and a flame that sways and breathes.
        drawRoundRect(coralSoft,Offset(cx-3f*unit,base-124f*unit+lift),Size(6f*unit,26f*unit),CornerRadius(3f*unit))
        val fx=cx; val fy=base-128f*unit+lift
        val h=(16f+flicker*5f)*unit; val sway=(flicker-0.5f)*4f*unit
        val flame=Path().apply { moveTo(fx,fy); cubicTo(fx+8f*unit,fy-h*0.4f,fx+4f*unit+sway,fy-h*0.8f,fx+sway,fy-h-6f*unit); cubicTo(fx-4f*unit+sway,fy-h*0.8f,fx-8f*unit,fy-h*0.4f,fx,fy); close() }
        drawCircle(amber.copy(alpha=0.22f+flicker*0.12f),radius=(22f+flicker*4f)*unit,center=Offset(fx,fy-h*0.5f))
        drawPath(flame,amberDeep)
        drawPath(Path().apply { moveTo(fx,fy); quadraticTo(fx+3f*unit,fy-h*0.4f,fx+sway*0.5f,fy-h*0.6f); quadraticTo(fx-3f*unit,fy-h*0.4f,fx,fy); close() },sun)
    }
}

/** The Candlr mark and wordmark, as on the web app's header. */
@Composable fun HeaderLogo(modifier: Modifier=Modifier) {
    Row(modifier.padding(start=4.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        androidx.compose.foundation.Image(painterResource(R.drawable.candlr_symbol),null,Modifier.height(32.dp))
        androidx.compose.foundation.Image(painterResource(R.drawable.candlr_wordmark),"Candlr",Modifier.height(24.dp),colorFilter=androidx.compose.ui.graphics.ColorFilter.tint(MaterialTheme.colorScheme.onSurface))
    }
}

// One look for every button in the app. These shadow the Material versions, so each screen picks them up.
@Composable fun FilledTonalButton(onClick: ()->Unit, modifier: Modifier=Modifier, enabled: Boolean=true, shapes: ButtonShapes=ButtonDefaults.shapes(),
    colors: ButtonColors=ButtonDefaults.filledTonalButtonColors(containerColor=MaterialTheme.colorScheme.primaryContainer,contentColor=MaterialTheme.colorScheme.onPrimaryContainer),
    content: @Composable RowScope.()->Unit) {
    androidx.compose.material3.FilledTonalButton(onClick=onClick,modifier=modifier.heightIn(min=48.dp),enabled=enabled,shapes=shapes,colors=colors,content=content)
}

/** Outlined in the accent colour, or in red when it deletes or signs something out. */
@Composable fun OutlinedButton(onClick: ()->Unit, modifier: Modifier=Modifier, enabled: Boolean=true, shapes: ButtonShapes=ButtonDefaults.shapes(), danger: Boolean=false,
    content: @Composable RowScope.()->Unit) {
    val tone=if(danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    androidx.compose.material3.OutlinedButton(onClick=onClick,modifier=modifier.heightIn(min=48.dp),enabled=enabled,shapes=shapes,
        colors=ButtonDefaults.outlinedButtonColors(contentColor=tone),border=BorderStroke(1.5.dp,tone.copy(alpha=if(enabled) 0.6f else 0.25f)),content=content)
}

@Composable fun Pill(text: String, active: Boolean) {
    Surface(shape=androidx.compose.foundation.shape.CircleShape,color=if(active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest) {
        Text(text,Modifier.padding(horizontal=10.dp,vertical=3.dp),style=MaterialTheme.typography.labelSmall,color=if(active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A feature and whether it is on: icon, name, a line of detail and a status pill. */
@Composable fun StatusCard(icon: Int, title: String, subtitle: String?=null, on: Boolean?=null, onLabel: String="On", offLabel: String="Off") {
    Surface(Modifier.fillMaxWidth(),shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.padding(16.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
            Surface(shape=androidx.compose.foundation.shape.CircleShape,color=if(on==true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer) {
                Box(Modifier.size(44.dp),contentAlignment=Alignment.Center) { Icon(painterResource(icon),null,tint=if(on==true) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer) }
            }
            Column(Modifier.weight(1f)) {
                Text(title,style=MaterialTheme.typography.titleMedium)
                subtitle?.let { Text(it,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            on?.let { Pill(if(it) onLabel else offLabel,it) }
        }
    }
}

@Composable fun FilterChip(selected: Boolean, onClick: ()->Unit, label: @Composable ()->Unit, modifier: Modifier=Modifier, enabled: Boolean=true, leadingIcon: @Composable (()->Unit)?=null) {
    androidx.compose.material3.FilterChip(selected=selected,onClick=onClick,label=label,modifier=modifier,enabled=enabled,leadingIcon=leadingIcon,
        colors=FilterChipDefaults.filterChipColors(selectedContainerColor=MaterialTheme.colorScheme.primaryContainer,selectedLabelColor=MaterialTheme.colorScheme.onPrimaryContainer,selectedLeadingIconColor=MaterialTheme.colorScheme.onPrimaryContainer),
        border=FilterChipDefaults.filterChipBorder(enabled,selected,selectedBorderColor=MaterialTheme.colorScheme.primary.copy(alpha=0.5f)))
}

/** A text field for secrets, with its own eye icon to reveal or hide what is typed. */
@Composable fun SecretField(
    value: String, onValueChange: (String)->Unit, modifier: Modifier=Modifier, label: @Composable (()->Unit)?=null,
    singleLine: Boolean=true, enabled: Boolean=true, keyboardOptions: KeyboardOptions=KeyboardOptions.Default, keyboardActions: KeyboardActions=KeyboardActions.Default,
) {
    var shown by remember { mutableStateOf(false) }
    SoftField(value,onValueChange,modifier,label=label,singleLine=singleLine,enabled=enabled,keyboardOptions=keyboardOptions,keyboardActions=keyboardActions,
        visualTransformation=if(shown) VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(),
        trailingIcon={ IconButton(onClick={shown=!shown}) { Icon(painterResource(if(shown) R.drawable.ic_eye_off else R.drawable.ic_eye),tr(if(shown) "Hide" else "Show")) } })
}
