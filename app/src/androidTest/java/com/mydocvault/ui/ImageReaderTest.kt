package com.mydocvault.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.mydocvault.ui.components.ZoomableImage
import com.mydocvault.ui.theme.MyDocVaultTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

class ImageReaderTest {
    @get:Rule val compose = createComposeRule()

    @Test fun svgPreviewCanZoomAndRejectsExternalEntities() {
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val image = File.createTempFile("preview", ".svg", cache)
        val unsafe = File.createTempFile("unsafe", ".svg", cache)
        try {
            image.writeText("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100">
                <circle cx="50" cy="50" r="45" fill="blue"/></svg>""")
            unsafe.writeText("""<!DOCTYPE svg [<!ENTITY ref SYSTEM "file:///missing">]>
                <svg xmlns="http://www.w3.org/2000/svg"><text>&ref;</text></svg>""")
            val current = mutableStateOf(image)
            var opened = false
            compose.setContent {
                MyDocVaultTheme(darkTheme = false) {
                    ZoomableImage(current.value.path) { opened = true }
                }
            }
            compose.waitUntil(10_000) {
                compose.onAllNodesWithContentDescription("Zoom in").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription("Zoom in").performClick()
            compose.onNodeWithText("150%").assertIsDisplayed()
            compose.onNodeWithContentDescription("Reset zoom").performClick()
            compose.onNodeWithText("100%").assertIsDisplayed()
            compose.runOnIdle { current.value = unsafe }
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText("Choose another app").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Choose another app").performClick()
            compose.runOnIdle { assertTrue(opened) }
        } finally {
            image.delete()
            unsafe.delete()
        }
    }
}
