package io.vogsphere.tetnic.wallet.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.ui.Persona
import io.vogsphere.tetnic.wallet.ui.components.Type
import io.vogsphere.tetnic.wallet.ui.theme.Tet

/** What the two words mean, in the same sentences wherever the app explains them. */
object PlainWords {
    const val TETNIC = "A tetnic is your own AI. It runs on your computer and remembers you."
    const val GROUP = "A group is several tetnics that check each other, so that no single one can cheat or lose your data."
}

/** The one question at the start. One tap answers it; the same page changes it later. */
@Composable
fun PersonaScreen(now: Persona?, onChoose: (Persona) -> Unit) =
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
        Text("What do you mainly want to do?", color = Tet.Ink, style = Type.page, textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = 6.dp))
        Persona.entries.forEach { p ->
            val shape = RoundedCornerShape(18.dp)
            Column(Modifier.widthIn(max = 460.dp).fillMaxWidth().clip(shape).background(if (p == now) Tet.CardHi else Tet.Card)
                .border(BorderStroke(if (p == now) 2.dp else 1.dp, if (p == now) Tet.Green else Tet.Line), shape).semantics { selected = p == now }
                .clickable(role = Role.Button) { onChoose(p) }.padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(p.label, color = Tet.Ink, style = Type.h)
                Text(p.below, color = Tet.Muted, style = Type.small)
            }
        }
        Text("You can change this at any time. Nothing gets lost.", color = Tet.Muted, style = Type.small, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
    }
