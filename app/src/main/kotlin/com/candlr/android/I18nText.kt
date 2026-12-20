package com.candlr.android

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit

/**
 * Same-package [Text] for strings. Kotlin prefers it over the material3 star import, so every label, row,
 * dialog and button in the app is translated here. Text that is not in the language table (a card's name,
 * notes, an address) is shown as it is.
 */
@Composable fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = LocalTextStyle.current,
) {
    val shown=I18n.tr(text)
    if(shown.indexOf(ACCENT_START)>=0) {
        val accent=SpanStyle(color=MaterialTheme.colorScheme.tertiary,fontWeight=FontWeight.SemiBold)
        val styled=buildAnnotatedString {
            var accented=false
            shown.forEach { ch -> when(ch) {
                ACCENT_START -> { pushStyle(accent); accented=true }
                ACCENT_END -> if(accented) { pop(); accented=false }
                else -> append(ch)
            } }
            if(accented) pop()
        }
        androidx.compose.material3.Text(
            text=styled,modifier=modifier,color=color,fontSize=fontSize,fontStyle=fontStyle,fontWeight=fontWeight,fontFamily=fontFamily,
            letterSpacing=letterSpacing,textDecoration=textDecoration,textAlign=textAlign,lineHeight=lineHeight,overflow=overflow,softWrap=softWrap,
            maxLines=maxLines,minLines=minLines,onTextLayout=onTextLayout ?: {},style=style)
        return
    }
    androidx.compose.material3.Text(
        text=shown,modifier=modifier,color=color,fontSize=fontSize,fontStyle=fontStyle,fontWeight=fontWeight,fontFamily=fontFamily,
        letterSpacing=letterSpacing,textDecoration=textDecoration,textAlign=textAlign,lineHeight=lineHeight,overflow=overflow,softWrap=softWrap,
        maxLines=maxLines,minLines=minLines,onTextLayout=onTextLayout,style=style)
}

/** Private-use markers around a number that the shared [Text] paints in the accent colour. */
const val ACCENT_START='\uE000'
const val ACCENT_END='\uE001'
/** Marks the first run of digits in [text] for the accent colour. */
fun accentNumber(text: String): String = Regex("\\d+").find(text)?.let { text.replaceRange(it.range,ACCENT_START+it.value+ACCENT_END) } ?: text
