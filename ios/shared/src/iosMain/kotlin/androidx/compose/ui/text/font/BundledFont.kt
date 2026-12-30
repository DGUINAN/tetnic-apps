package androidx.compose.ui.text.font

import android.content.Bundled

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
fun Font(f: Bundled, weight: FontWeight, variationSettings: FontVariation.Settings): Font =
    androidx.compose.ui.text.platform.Font("${f.file}-${weight.weight}", f.bytes(), weight, FontStyle.Normal, variationSettings)
