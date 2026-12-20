@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.candlr.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import com.candlr.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

/** Where the camera app writes; overwritten by the next shot and deleted once read. */
fun cameraFile(context: android.content.Context) = File(context.cacheDir,"camera/photo.jpg").also { it.parentFile!!.mkdirs() }
fun cameraUri(context: android.content.Context): android.net.Uri =
    androidx.core.content.FileProvider.getUriForFile(context,context.packageName+".photos",cameraFile(context))
/** A camera shot can be far over the upload limit, so it is scaled down and turned upright here. */
fun readCameraPhoto(context: android.content.Context): ByteArray {
    val file=cameraFile(context)
    try {
        require(file.length()>0) {"Could not read the image"}
        require(file.length()<=64*1024*1024) {"Image is too large (8 MB max)"}
        val bitmap=decodePhoto(file.readBytes(),maxBytes=64*1024*1024)
        return ByteArrayOutputStream().also {bitmap.compress(Bitmap.CompressFormat.JPEG,90,it);bitmap.recycle()}.toByteArray()
    } finally { file.delete() }
}

fun decodePhoto(bytes: ByteArray, limit: Int=2400, maxBytes: Int=8*1024*1024): Bitmap {
    require(bytes.size<=maxBytes) {"Image is too large (8 MB max)"}
    val bounds=BitmapFactory.Options().apply {inJustDecodeBounds=true}
    BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
    require(bounds.outWidth>0 && bounds.outHeight>0) {"This file is not a supported image"}
    var sample=1
    while(maxOf(bounds.outWidth,bounds.outHeight)/sample>limit) sample*=2
    val bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply {inSampleSize=sample}) ?: throw IllegalArgumentException("Could not read the image")
    val orientation=runCatching {ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION,ExifInterface.ORIENTATION_NORMAL)}.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    val matrix=Matrix()
    when(orientation) {
        ExifInterface.ORIENTATION_ROTATE_90->matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180->matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270->matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL->matrix.postScale(-1f,1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL->matrix.postScale(1f,-1f)
        ExifInterface.ORIENTATION_TRANSPOSE->{matrix.postScale(-1f,1f);matrix.postRotate(270f)}
        ExifInterface.ORIENTATION_TRANSVERSE->{matrix.postScale(-1f,1f);matrix.postRotate(90f)}
    }
    return if(matrix.isIdentity) bitmap else Bitmap.createBitmap(bitmap,0,0,bitmap.width,bitmap.height,matrix,true).also {bitmap.recycle()}
}
@Composable fun CropPhoto(bytes: ByteArray, cancel: ()->Unit, save: (ByteArray)->Unit) {
    val bitmap=remember(bytes) {decodePhoto(bytes)}
    var side by remember {mutableFloatStateOf(1f)};var zoom by remember {mutableFloatStateOf(1f)};var offset by remember {mutableStateOf(Offset.Zero)}
    val scale=side/minOf(bitmap.width,bitmap.height)*zoom
    fun clamp(value: Offset): Offset {val currentScale=side/minOf(bitmap.width,bitmap.height)*zoom;val x=maxOf(0f,(bitmap.width*currentScale-side)/2);val y=maxOf(0f,(bitmap.height*currentScale-side)/2);return Offset(value.x.coerceIn(-x,x),value.y.coerceIn(-y,y))}
    ModalBottomSheet(onDismissRequest=cancel,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
        Column(Modifier.padding(24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
            Text("Crop photo",style=MaterialTheme.typography.titleLarge)
            Canvas(Modifier.fillMaxWidth().aspectRatio(1f).clip(androidx.compose.foundation.shape.CircleShape).onSizeChanged {side=it.width.toFloat()}.pointerInput(bitmap,side) {
                detectTransformGestures {_,pan,factor,_->zoom=(zoom*factor).coerceIn(1f,5f);offset=clamp(offset+pan)}
            }) {
                withTransform({translate((size.width-bitmap.width*scale)/2+offset.x,(size.height-bitmap.height*scale)/2+offset.y);scale(scale,scale,Offset.Zero)}) {drawImage(bitmap.asImageBitmap())}
            }
            Slider(zoom,{zoom=it;offset=clamp(offset)},valueRange=1f..5f)
            Text("Drag to reposition. Pinch or use the slider to zoom.")
            Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Button(onClick={
                    val output=Bitmap.createBitmap(800,800,Bitmap.Config.ARGB_8888)
                    val matrix=Matrix().apply {
                        postScale(scale*800/side,scale*800/side)
                        postTranslate(((side-bitmap.width*scale)/2+offset.x)*800/side,((side-bitmap.height*scale)/2+offset.y)*800/side)
                    }
                    AndroidCanvas(output).apply {drawColor(android.graphics.Color.WHITE);drawBitmap(bitmap,matrix,Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))}
                    val data=ByteArrayOutputStream().also {output.compress(Bitmap.CompressFormat.JPEG,90,it)}.toByteArray();output.recycle();save(data)
                }) {Text("Use photo")}
                TextButton(onClick=cancel) {Text("Cancel")}
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    DisposableEffect(bitmap) {onDispose {bitmap.recycle()}}
}
/** Decoded avatars stay in memory and server photos on disk, so scrolling never reloads them. */
object PhotoCache {
    private val memory=object: android.util.LruCache<String,Bitmap>(24*1024*1024) { override fun sizeOf(key: String, value: Bitmap)=value.byteCount }
    fun peek(key: String): Bitmap? = memory.get(key)
    private fun disk(app: android.app.Application, key: String) = File(File(app.cacheDir,"photos").also {it.mkdirs()},
        java.security.MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") {"%02x".format(it)})
    fun load(app: android.app.Application, api: Api?, key: String, path: String): Bitmap? {
        memory.get(key)?.let {return it}
        val bytes=if(api==null) File(path).readBytes() else {
            val cached=disk(app,key)
            if(cached.isFile) cached.readBytes() else api.request(path).also {runCatching {cached.writeBytes(it)}}
        }
        return decodePhoto(bytes,512).also {memory.put(key,it)}
    }
    /** Private photos are not kept once the account or mode changes. */
    fun clear(app: android.app.Application) { memory.evictAll(); File(app.cacheDir,"photos").deleteRecursively() }
}
@Composable fun Avatar(model: AppModel, person: Person, modifier: Modifier=Modifier) {
    val path=person.imageUrl
    val key=remember(path,model.base,model.connected) { path?.let {(if(model.connected) model.base else "local")+"|"+it} }
    var image by remember(key) { mutableStateOf(key?.let {PhotoCache.peek(it)}?.asImageBitmap()) }
    LaunchedEffect(key) {
        if(key!=null && path!=null && image==null) image=withContext(Dispatchers.IO) {
            runCatching {PhotoCache.load(model.getApplication(),if(model.connected) model.store?.api else null,key,path)}.getOrNull()
        }?.asImageBitmap()
    }
    val shown=image
    if(shown!=null) androidx.compose.foundation.Image(shown,person.name,modifier,contentScale=androidx.compose.ui.layout.ContentScale.Crop)
    else Box(modifier,contentAlignment=androidx.compose.ui.Alignment.Center) {Text(person.name.split(" ").filter {it.isNotBlank()}.take(2).joinToString("") {it.take(1)}.uppercase())}
}
fun Store.savePhoto(person: Person, bytes: ByteArray?, remove: Boolean): Person {
    if(bytes==null && !remove) return person
    val saved=if(api!=null) {
        if(remove) json.decodeFromJsonElement<Person>(api.call("/people/${person.id}/image","DELETE"))
        else {
            val boundary="candlr-${java.util.UUID.randomUUID()}"
            val body="--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"photo.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n".toByteArray()+bytes!!+"\r\n--$boundary--\r\n".toByteArray()
            json.decodeFromString<Person>(api.request("/people/${person.id}/image","POST",body,"multipart/form-data; boundary=$boundary").toString(Charsets.UTF_8))
        }
    } else {
        if(remove) person.copy(imageUrl=null) else {
            val parent=localPhotoDirectory()
            val target=File(parent,"${java.util.UUID.randomUUID()}.jpg")
            target.writeBytes(bytes!!)
            person.copy(imageUrl=target.absolutePath)
        }
    }
    commit(snapshot.copy(people=snapshot.people.map {if(it.id==saved.id) saved else it}))
    if(api==null && person.imageUrl!=saved.imageUrl) person.imageUrl?.let {File(it).delete()}
    return saved
}

fun loadPhoto(store: Store, address: String): ByteArray {
    if(store.api!=null) return store.api.request("/images/preview","POST",buildJsonObject {put("url",address)}.toString().toByteArray())
    var url=java.net.URI(address.trim())
    repeat(6) {hop->
        require(url.scheme in listOf("http","https") && !url.host.isNullOrBlank() && url.userInfo==null) {"Enter an http:// or https:// image URL"}
        val connection=url.toURL().openConnection() as java.net.HttpURLConnection
        connection.instanceFollowRedirects=false;connection.connectTimeout=15000;connection.readTimeout=30000
        try {
            val code=connection.responseCode
            if(code in listOf(301,302,303,307,308)) {
                require(hop<5) {"Too many image redirects"}
                url=url.resolve(connection.getHeaderField("Location") ?: throw IllegalArgumentException("Image redirect has no destination"))
            } else {
                require(code in 200..299) {"Image server returned HTTP $code"}
                return connection.inputStream.use {readLimited(it,8*1024*1024)}
            }
        } finally {connection.disconnect()}
    }
    throw IllegalArgumentException("Too many image redirects")
}
