package io.github.khaliltabbal.tabbalia

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.time.Duration

/** A QR code is scanned at once; a link may wait until the evening. */
val CODE_LIFETIME: Duration = Duration.ofMinutes(10)
val LINK_LIFETIME: Duration = Duration.ofHours(24)

/** Prepares an invitation, then shows its [code]. */
@Composable
fun AddPhoneScreen(
    code: InviteLink?,
    busy: Boolean,
    failed: Boolean,
    onCode: (name: String, alerts: Boolean) -> Unit,
    onLink: (name: String, alerts: Boolean) -> Unit,
    onBack: () -> Unit,
) = Page(R.string.phone_add_title, onBack) {
    if (code != null) {
        QrCode(code.toString())
        Paragraph(stringResource(R.string.phone_scan))
        Paragraph(stringResource(R.string.phone_scan_limits))
        return@Page
    }
    var name by rememberSaveable { mutableStateOf("") }
    var alerts by rememberSaveable { mutableStateOf(false) }
    NameField(R.string.phone_whose, name) { name = it }
    YesNo(R.string.phone_alerts, alerts) { alerts = it }
    if (failed) Failure()
    val ready = name.isNotBlank() && !busy
    Choice(stringResource(R.string.phone_code), selected = ready, 20.sp, Modifier.fillMaxWidth(), enabled = ready) { onCode(name.trim(), alerts) }
    Choice(stringResource(R.string.phone_link), selected = false, 20.sp, Modifier.fillMaxWidth(), enabled = ready) { onLink(name.trim(), alerts) }
    Paragraph(stringResource(R.string.phone_link_explained))
}

/** Opened by an invitation: nothing happens without a clear yes. */
@Composable
fun JoinScreen(
    link: InviteLink,
    alreadyIn: Boolean,
    follows: Boolean,
    busy: Boolean,
    failed: Boolean,
    refused: Boolean,
    onJoin: (name: String) -> Unit,
    onBack: () -> Unit,
) = Page(R.string.join_title, onBack) {
    if (alreadyIn) {
        Paragraph(stringResource(R.string.join_already))
        return@Page
    }
    if (refused) {
        Paragraph(stringResource(R.string.join_refused))
        return@Page
    }
    var name by rememberSaveable { mutableStateOf("") }
    val first = link.key == null
    Paragraph(
        stringResource(
            when {
                first -> R.string.join_first
                follows -> R.string.join_follow
                else -> R.string.join_explained
            },
        ),
    )
    Paragraph(stringResource(R.string.join_server, link.host))
    if (first) NameField(R.string.join_who, name) { name = it }
    if (failed) Failure()
    val ready = !busy && (!first || name.isNotBlank())
    Choice(stringResource(R.string.join_yes), selected = ready, 20.sp, Modifier.fillMaxWidth(), enabled = ready) { onJoin(name.trim()) }
    Choice(stringResource(R.string.join_no), selected = false, 20.sp, Modifier.fillMaxWidth(), onClick = onBack)
}

/** Two frequent names in one tap, or any other. */
@Composable
private fun NameField(question: Int, name: String, onName: (String) -> Unit) {
    BigText(stringResource(question), 26.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(R.string.name_dad, R.string.name_mum).map { stringResource(it) }.forEach {
            Choice(it, selected = name == it, 20.sp, Modifier.weight(1f)) { onName(it) }
        }
    }
    OutlinedTextField(
        value = name,
        onValueChange = { onName(it.take(Family.MAX_NAME)) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.name), fontSize = 18.sp) },
        textStyle = LocalTextStyle.current.copy(fontSize = 22.sp, lineHeight = 30.sp),
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
    )
}

@Composable
private fun QrCode(text: String) {
    // Zero margin: the white frame is drawn around it.
    val code = remember(text) { QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0) }
    val description = stringResource(R.string.qr_code)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Surface(Modifier.widthIn(max = 360.dp), color = Color.White) {
            Canvas(Modifier.padding(8.dp).fillMaxWidth().aspectRatio(1f).semantics { contentDescription = description }) {
                val module = size.width / code.width
                for (y in 0 until code.height) {
                    for (x in 0 until code.width) {
                        // Slightly larger than a module: no thin white lines between them.
                        if (code[x, y]) drawRect(Color.Black, Offset(x * module, y * module), Size(module + 0.5f, module + 0.5f))
                    }
                }
            }
        }
    }
}
