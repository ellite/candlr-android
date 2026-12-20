package com.candlr.android

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** Light, dark and system as small pictures of the app, and the phone's colours as an option. */
@Composable fun AppearancePage(model: AppModel) {
    val context=LocalContext.current
    val light=candlrScheme(context,false,false)
    val dark=candlrScheme(context,true,false)
    Text("Language",style=MaterialTheme.typography.titleMedium)
    Choice(model.preferences.getString("language","system") ?: "system",listOf("system")+I18n.languages,{ code -> model.setLanguage(code); context.findActivity()?.recreate() },Modifier.fillMaxWidth(),
        labels=mapOf("system" to tr("System default"))+I18n.languages.associateWith { languageName(it) })
    Row(Modifier.fillMaxWidth().selectableGroup(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        listOf("System","Light","Dark").forEach { option ->
            ThemeChoice(model.theme==option,{model.changeTheme(option)},Modifier.weight(1f)) {
                MiniScreen(if(option=="Dark") dark else light,if(option=="System") dark else null)
                Text(option,style=MaterialTheme.typography.labelLarge)
            }
        }
    }
    if(Build.VERSION.SDK_INT>=31) {
        val dynamicLight=candlrScheme(context,false,true)
        Panel {
            Row(Modifier.fillMaxWidth().selectable(model.dynamicColor,role=Role.Switch) {model.changeDynamicColor(!model.dynamicColor)}.padding(horizontal=16.dp,vertical=12.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                Swatch(dynamicLight.primary,dynamicLight.tertiary)
                Column(Modifier.weight(1f)) {
                    Text("Use wallpaper colors",style=MaterialTheme.typography.bodyLarge)
                    Text("Follow the colors of your phone",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(model.dynamicColor,null)
            }
        }
    }
}

@Composable private fun ThemeChoice(selected: Boolean, onClick: ()->Unit, modifier: Modifier, content: @Composable ColumnScope.()->Unit) {
    Surface(modifier,shape=MaterialTheme.shapes.large,color=if(selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        border=if(selected) androidx.compose.foundation.BorderStroke(2.dp,MaterialTheme.colorScheme.primary) else null) {
        Column(Modifier.selectable(selected,role=Role.RadioButton,onClick=onClick).padding(vertical=10.dp,horizontal=14.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp),content=content)
    }
}

/** The dashboard in miniature. With [second], that scheme takes the half below the diagonal. */
@Composable private fun MiniScreen(first: ColorScheme, second: ColorScheme?) {
    Canvas(Modifier.fillMaxWidth().aspectRatio(0.72f).clip(MaterialTheme.shapes.medium)) {
        screen(first)
        if(second!=null) clipPath(Path().apply { moveTo(size.width,0f);lineTo(size.width,size.height);lineTo(0f,size.height);close() }) { screen(second) }
    }
}

private fun DrawScope.screen(colors: ColorScheme) {
    val unit=size.width/100f
    fun block(color: Color,x: Float,y: Float,width: Float,height: Float,radius: Float) = drawRoundRect(color,Offset(x*unit,y*unit),Size(width*unit,height*unit),CornerRadius(radius*unit))
    drawRect(colors.background)
    block(colors.onBackground,10f,12f,44f,8f,4f)
    for(card in 0..2) {
        val top=32f+card*26f
        block(colors.surfaceContainer,8f,top,84f,22f,8f)
        drawCircle(colors.primary,6f*unit,Offset(21f*unit,(top+11f)*unit))
        block(colors.onSurface,33f,top+5f,36f,4.5f,2f)
        block(colors.onSurfaceVariant,33f,top+13f,24f,4.5f,2f)
    }
    drawCircle(colors.tertiary,10f*unit,Offset(80f*unit,size.height-16f*unit))
}

/** A circle of one colour, or of two split along the diagonal. */
@Composable private fun Swatch(color: Color, second: Color) {
    Canvas(Modifier.size(40.dp).clip(androidx.compose.foundation.shape.CircleShape)) {
        drawRect(color)
        drawPath(Path().apply { moveTo(size.width,0f);lineTo(size.width,size.height);lineTo(0f,size.height);close() },second)
    }
}
