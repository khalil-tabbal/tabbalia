package io.github.khaliltabbal.tabbalia

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.ZonedDateTime

private const val ALL = "*"

/**
 * Le pays dont les rappels suivent l'heure. [chosen] est null au premier lancement : rien n'est
 * choisi d'avance, et il n'y a pas de retour possible sans réponse.
 */
@Composable
fun CountryScreen(now: ZonedDateTime, chosen: Place?, phone: Place, onPick: (Place) -> Unit, onBack: () -> Unit) {
    // Vide : raccourcis ; « * » : tous les pays ; sinon, le code d'un pays qui a plusieurs heures.
    var list by rememberSaveable { mutableStateOf("") }
    val shortcuts = remember(phone, chosen) {
        listOfNotNull(chosen, phone, Place.MOROCCO_PLACE, Place.FRANCE).filter { it.country != null }.distinctBy { it.country }
    }

    Surface(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.safeDrawingPadding(),
            // Chaque liste s'ouvre sur son début.
            state = remember(list) { LazyListState() },
            contentPadding = PaddingValues(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    when {
                        list != "" -> ScreenTitle(R.string.country) { list = "" }
                        chosen != null -> ScreenTitle(R.string.country, onBack)
                    }
                    BigText(stringResource(R.string.where_are_you), 26.sp)
                    Text(stringResource(R.string.country_explained), fontSize = 20.sp, lineHeight = 28.sp)
                }
            }
            when (list) {
                "" -> {
                    items(shortcuts) { PlaceButton(it.country!!, it, now, it.country == chosen?.country, onPick) }
                    item { SecondaryButton(R.string.other_country, Palette.Blue) { list = ALL } }
                }

                ALL -> items(Place.countries()) { (region, name) ->
                    SecondaryButton(name, Palette.Blue) {
                        Place.inCountry(region).let { if (it.size == 1) onPick(it.single()) else list = region }
                    }
                }

                else -> items(Place.inCountry(list)) { PlaceButton(it.city, it, now, it == chosen, onPick) }
            }
        }
    }
}

@Composable
private fun PlaceButton(name: String, place: Place, now: ZonedDateTime, chosen: Boolean, onPick: (Place) -> Unit) {
    Button(
        onClick = { onPick(place) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp).semantics { selected = chosen },
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(2.dp, Palette.Blue),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (chosen) Palette.Blue else Color.White,
            contentColor = if (chosen) Color.White else Palette.Blue,
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    ) {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(name, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Start)
            BigText(now.withZoneSameInstant(place.zone).toLocalTime().asTime(), 28.sp)
        }
    }
}
