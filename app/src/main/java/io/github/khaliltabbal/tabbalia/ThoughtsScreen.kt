package io.github.khaliltabbal.tabbalia

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Pensées ajoutées par la personne ou ses proches, en plus de celles de l'application. */
@Composable
fun ThoughtsScreen(own: List<String>, onAdd: (String) -> Unit, onRemove: (String) -> Unit, onBack: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ScreenTitle(R.string.thoughts, onBack)
            Text(stringResource(R.string.thoughts_explained), fontSize = 20.sp, lineHeight = 28.sp)
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(Thoughts.MAX_LENGTH) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.thought_new), fontSize = 18.sp) },
                textStyle = LocalTextStyle.current.copy(fontSize = 22.sp, lineHeight = 30.sp),
                shape = RoundedCornerShape(14.dp),
            )
            Choice(
                stringResource(R.string.thought_add),
                selected = text.isNotBlank(),
                20.sp,
                Modifier.fillMaxWidth(),
                enabled = text.isNotBlank(),
            ) {
                onAdd(text)
                text = ""
            }
            own.forEach { thought ->
                val remove = stringResource(R.string.thought_remove_this, thought)
                Surface(shape = RoundedCornerShape(14.dp), color = Palette.Mist, contentColor = Palette.Ink) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(thought, fontSize = 22.sp, lineHeight = 30.sp)
                        Choice(
                            stringResource(R.string.thought_remove),
                            selected = false,
                            18.sp,
                            Modifier.semantics { contentDescription = remove },
                            padding = 18.dp,
                        ) { onRemove(thought) }
                    }
                }
            }
        }
    }
}
