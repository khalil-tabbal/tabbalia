package io.github.khaliltabbal.tabbalia

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h1100dp-xxhdpi")
class FamilyScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val now = LocalDateTime.of(2027, 1, 14, 14, 30).toInstant(ZoneOffset.UTC)
    private val link = InviteLink("tabbalia.example.org", "a".repeat(43), "b".repeat(43))

    private fun relative(name: String, sentMinutesAgo: Long, vararg statuses: DoseStatus) = Relative(
        name,
        name,
        "key",
        SharedDoses(
            now.minusSeconds(sentMinutesAgo * 60),
            Place("GMT"),
            statuses.mapIndexed { i, status ->
                val at = LocalDateTime.of(2027, 1, 14, 7 + 3 * i, 0)
                SharedDose(at, at.toInstant(ZoneOffset.UTC), status)
            },
        ),
    )

    private val taken = DoseStatus.TAKEN
    private val later = DoseStatus.LATER
    private val family = FamilyState(
        now,
        "Khadija",
        listOf(
            relative("Papa", 20, taken, taken, DoseStatus.MISSED, later, later, later),
            relative("Maman", 300, taken, later, later, later, later, later),
            relative("Tante", 20, taken, taken, taken, later, later, later),
        ),
        alerts = true,
        removed = false,
    )

    private fun show(fontScale: Float = 1.1f, content: @Composable () -> Unit) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
            TabbaliaTheme { content() }
        }
    }

    private var removed: String? = null

    @Composable
    private fun Family(state: FamilyState) =
        FamilyScreen(state, busy = false, failed = false, onAlerts = {}, onAdd = {}, onRemove = { removed = it.name }, onLeave = {}, onBack = {})

    @Test
    fun `a missed dose and a silent phone look different`() {
        show { Family(family) }
        compose.capture("family")
        compose.onNodeWithText("Oubli à\u00A013h").assertIsDisplayed()
        compose.onNodeWithText("Pas de nouvelles").assertIsDisplayed()
        compose.onNodeWithText("3 sur 6").assertExists()
        compose.onNodeWithContentDescription("10h, Pas de nouvelles").assertIsDisplayed()
        assertEquals(1, compose.onAllNodesWithContentDescription("13h, Oublié").fetchSemanticsNodes().size)
    }

    @Test
    fun `removing a phone asks first`() {
        show { Family(family) }
        compose.onNodeWithContentDescription("Retirer le téléphone\u00A0: Maman").performScrollTo().performClick()
        assertEquals(null, removed)
        compose.onNodeWithText("Oui, retirer").performScrollTo().performClick()
        assertEquals("Maman", removed)
    }

    @Test
    fun `large text still fits`() {
        show(fontScale = 1.6f) { Family(family) }
        compose.capture("family-large")
        compose.onNodeWithText("Quitter la famille").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `a phone without a family learns how to join one`() {
        show { Family(FamilyState(now, null, emptyList(), alerts = false, removed = true)) }
        compose.capture("family-none")
        compose.onNodeWithText("retiré de la famille", substring = true).assertIsDisplayed()
    }

    @Composable
    private fun Add(code: InviteLink?, onCode: (String, Boolean) -> Unit = { _, _ -> }) =
        AddPhoneScreen(code, busy = false, failed = false, onCode = onCode, onLink = { _, _ -> }, onBack = {})

    @Test
    fun `an invitation needs a name`() {
        var asked: Pair<String, Boolean>? = null
        show { Add(null) { name, alerts -> asked = name to alerts } }
        compose.onNodeWithText("Afficher le code").assertIsNotEnabled()
        compose.onNodeWithText("Papa").performClick()
        compose.capture("add-phone")
        compose.onNodeWithText("Afficher le code").performClick()
        assertEquals("Papa" to false, asked)
    }

    @Test
    fun `the code on screen can be scanned`() {
        show { Add(link) }
        compose.capture("add-phone-code")
        val image = javax.imageio.ImageIO.read(File("build/captures/add-phone-code.png"))
        val pixels = image.getRGB(0, 0, image.width, image.height, null, 0, image.width)
        val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(image.width, image.height, pixels)))
        assertEquals(link, InviteLink.parse(QRCodeReader().decode(bitmap).text))
    }

    @Test
    fun `only the first phone chooses its name`() {
        var joined: String? = null
        val first = link.copy(key = null)
        show { JoinScreen(first, alreadyIn = false, follows = false, busy = false, failed = false, refused = false, onJoin = { joined = it }, onBack = {}) }
        compose.onNodeWithText("Oui, rejoindre").assertIsNotEnabled()
        compose.onNodeWithText("Nom").performTextInput("Khadija")
        compose.capture("join-first")
        compose.onNodeWithText("Oui, rejoindre").performClick()
        assertEquals("Khadija", joined)
    }

    @Test
    fun `an invited phone only confirms`() {
        show { JoinScreen(link, alreadyIn = false, follows = false, busy = false, failed = true, refused = false, onJoin = {}, onBack = {}) }
        compose.capture("join")
        compose.onNodeWithText("Nom").assertDoesNotExist()
        compose.onNodeWithText("tabbalia.example.org", substring = true).assertIsDisplayed()
        compose.onNodeWithText("réessayez", substring = true).assertIsDisplayed()
    }
}
