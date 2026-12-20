package com.candlr.android

import android.text.method.LinkMovementMethod
import android.widget.TextView
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.viewinterop.AndroidView
import io.noties.markwon.Markwon
import io.noties.markwon.AbstractMarkwonPlugin
import io.noties.markwon.MarkwonConfiguration
import io.noties.markwon.linkify.LinkifyPlugin

@Composable fun Markdown(notes: String) {
    val color=MaterialTheme.colorScheme.onSurface.toArgb()
    val links=(if(MaterialTheme.colorScheme.background.luminance()<0.5f) androidx.compose.ui.graphics.Color(0xFF818CF8) else androidx.compose.ui.graphics.Color(0xFF4338CA)).toArgb()
    AndroidView(factory={context->TextView(context).apply {setTextIsSelectable(true);movementMethod=LinkMovementMethod.getInstance()}},update={view->
        view.setTextColor(color);view.setLinkTextColor(links)
        // No HTML or remote-image plugin: Markdown renders to native spans.
        Markwon.builder(view.context).usePlugin(LinkifyPlugin.create()).usePlugin(object: AbstractMarkwonPlugin() {
            override fun configureConfiguration(builder: MarkwonConfiguration.Builder) {
                builder.linkResolver {target,link->
                    val uri=android.net.Uri.parse(link)
                    if(uri.scheme?.lowercase() in listOf("http","https","mailto","tel","geo")) runCatching {target.context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,uri))}
                }
            }
        }).build().setMarkdown(view,notes)
    })
}
