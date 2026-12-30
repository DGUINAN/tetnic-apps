package androidx.compose.ui.graphics

import android.graphics.Bitmap

/** The picture as Compose draws it. */
fun Bitmap.asImageBitmap(): ImageBitmap = skia.toComposeImageBitmap()
