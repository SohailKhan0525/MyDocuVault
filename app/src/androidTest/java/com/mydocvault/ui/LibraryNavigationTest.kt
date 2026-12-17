package com.mydocvault.ui

import androidx.compose.ui.test.*
import androidx.compose.ui.graphics.asAndroidBitmap
import android.graphics.Bitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.compose.rememberNavController
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.mydocvault.data.db.VaultDatabase
import com.mydocvault.data.entity.DocumentEntity
import com.mydocvault.data.entity.FolderEntity
import com.mydocvault.data.entity.starKey
import com.mydocvault.data.preferences.UserPreferences
import com.mydocvault.data.repository.VaultRepositoryImpl
import com.mydocvault.ui.screens.HomeScreen
import com.mydocvault.ui.theme.MyDocVaultTheme
import com.mydocvault.utils.*
import com.mydocvault.viewmodel.HomeViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class LibraryNavigationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun filtersAndStarsFindNestedFilesAndNotes() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(app, VaultDatabase::class.java).build()
        val prefs = UserPreferences(app)
        val repo = VaultRepositoryImpl(db.folderDao(), db.documentDao(), db, VaultAccess(), VaultFileManager(app, prefs))
        val now = System.currentTimeMillis()
        val ticket = DocumentEntity(1, "Train ticket.pdf", 1, "sample", "pdf", "Agra", now, now)
        try {
            runBlocking {
                db.folderDao().insert(FolderEntity(1, "Travel"))
                db.documentDao().insert(ticket)
                db.documentDao().insert(DocumentEntity(2, "Reading list.md", null, "fixture", "text", null, now, now))
            }
            val vm = HomeViewModel(repo, prefs, UpdateChecker(OkHttpClient()), SavedStateHandle())
            compose.setContent { MyDocVaultTheme(false) { HomeScreen(rememberNavController(), vm) } }
            fun waitFor(label: String) {
                compose.waitUntil(10000) { compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
            }
            waitFor("Travel")
            compose.onNodeWithText(ticket.name).assertDoesNotExist()
            compose.onNodeWithText("PDFs").performClick()
            waitFor(ticket.name)
            compose.onNodeWithContentDescription("Star ${ticket.name}").performClick()
            compose.waitUntil(10000) {
                compose.onAllNodesWithContentDescription("Unstar ${ticket.name}").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Starred").performClick()
            compose.onNodeWithText(ticket.name).assertIsDisplayed()
            compose.onNodeWithText("Reading list.md").assertDoesNotExist()
            compose.onNodeWithContentDescription("Search").performClick()
            compose.onNode(hasSetTextAction()).performTextInput("agra")
            compose.onNodeWithText(ticket.name).assertIsDisplayed()
            compose.onNode(hasSetTextAction()).performTextReplacement("unrelated")
            compose.onNodeWithText("No matches").assertIsDisplayed()
            compose.onNodeWithText("Clear search").performClick()
            compose.onNodeWithText("Recent").performClick()
            compose.onNodeWithText("Reading list.md").assertIsDisplayed()
            compose.waitForIdle()
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            app.openFileOutput("library-fixture.png", android.content.Context.MODE_PRIVATE).use {
                image.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally {
            runBlocking { if (ticket.starKey in prefs.starredFiles.first()) prefs.toggleStar(ticket.starKey) }
            db.close()
        }
    }
}
