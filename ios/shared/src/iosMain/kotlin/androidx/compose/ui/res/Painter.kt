package androidx.compose.ui.res

import android.content.Bundled
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap

@Composable
fun painterResource(f: Bundled): Painter = remember(f) { BitmapPainter(org.jetbrains.skia.Image.makeFromEncoded(f.bytes()).toComposeImageBitmap()) }
