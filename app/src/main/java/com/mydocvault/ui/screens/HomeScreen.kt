package com.mydocvault.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mydocvault.data.entity.*
import com.mydocvault.ui.components.*
import com.mydocvault.ui.navigation.NavRoutes
import com.mydocvault.utils.*
import com.mydocvault.viewmodel.HomeViewModel

private enum class Shelf(val title: String) { Browse("Browse"), Recent("Recent"), Starred("Starred") }
private enum class Order(val label: String) { Date("Last modified"), Name("Name"), Format("File type") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(navController: NavController, viewModel: HomeViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val folder by viewModel.folder.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val files by viewModel.documents.collectAsStateWithLifecycle()
    val stars by viewModel.stars.collectAsStateWithLifecycle()
    val message by viewModel.actionMessage.collectAsStateWithLifecycle()
    val progress by viewModel.importProgress.collectAsStateWithLifecycle()
    val creatingPdf by viewModel.isCreatingPdf.collectAsStateWithLifecycle()
    val update by viewModel.updateInfo.collectAsStateWithLifecycle()
    val download by viewModel.downloadProgress.collectAsStateWithLifecycle()
    val home = viewModel.folderId == null
    val snackbar = remember { SnackbarHostState() }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var shelf by rememberSaveable { mutableStateOf(Shelf.Browse) }
    var filter by rememberSaveable { mutableStateOf("All") }
    var order by rememberSaveable { mutableStateOf(Order.Date) }
    var add by rememberSaveable { mutableStateOf(false) }
    var newFolder by rememberSaveable { mutableStateOf(false) }
    var renameFolder by remember { mutableStateOf<FolderEntity?>(null) }
    var renameFile by remember { mutableStateOf<DocumentEntity?>(null) }
    var deleteFolder by remember { mutableStateOf<FolderEntity?>(null) }
    var deleteFile by remember { mutableStateOf<DocumentEntity?>(null) }
    val selectFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        viewModel.importFiles(context, it)
    }
    val selectPhotos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) {
        viewModel.importFiles(context, it)
    }
    val selectPages = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        if (it.isNotEmpty()) viewModel.createPdfFromImages(context, it)
    }
    fun closeSearch() {
        searching = false
        query = ""
        filter = "All"
    }
    fun selectShelf(next: Shelf) {
        closeSearch()
        shelf = next
    }
    fun pickPhotos() = selectPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    fun pickFiles() = selectFiles.launch(arrayOf("*/*"))
    fun makePdf() = selectPages.launch(arrayOf("image/*"))
    BackHandler(searching || filter != "All" || shelf != Shelf.Browse) {
        if (searching || filter != "All") closeSearch() else selectShelf(Shelf.Browse)
    }
    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); viewModel.clearActionMessage() }
    }
    LaunchedEffect(Unit) { if (home) viewModel.checkForUpdate(context.applicationContext) }
    val allFolders = remember(folders) { folders.associateBy { it.id } }
    val scoped = remember(files, shelf, stars, searching, filter) {
        when {
            shelf == Shelf.Starred -> files.filter { it.starKey in stars }
            shelf == Shelf.Recent || searching || filter != "All" -> files
            else -> files.filter { it.folderId == viewModel.folderId }
        }
    }
    val visibleFolders = remember(folders, query, shelf, searching, filter) {
        if (shelf != Shelf.Browse || filter !in listOf("All", "Folders")) emptyList()
        else folders.filter { (searching || filter == "Folders" || it.parentFolderId == viewModel.folderId) &&
            it.name.contains(query.trim(), true) }
    }
    val visibleFiles = remember(scoped, query, filter, order, shelf) {
        val search = query.trim()
        val matches = scoped.filter { doc ->
            (filter == "All" || doc.libraryGroup() == filter) &&
                (doc.name.contains(search, true) || doc.notes?.contains(search, true) == true)
        }
        when {
            shelf == Shelf.Recent || order == Order.Date -> matches
            order == Order.Format -> matches.sortedWith(compareBy({ it.libraryGroup() }, { it.name.lowercase() }))
            else -> matches.sortedBy { it.name.lowercase() }
        }
    }
    val groups = remember(files, stars, shelf, folders) {
        val available = if (shelf == Shelf.Starred) files.filter { it.starKey in stars } else files
        buildList {
            add("All")
            if (shelf == Shelf.Browse && folders.isNotEmpty()) add("Folders")
            addAll(available.map { it.libraryGroup() }.distinct().sorted())
        }
    }
    LaunchedEffect(groups) {
        if (filter !in groups && files.isNotEmpty()) filter = "All"
    }
    val grid = rememberLazyGridState()
    var previousSelection by remember { mutableStateOf(listOf(shelf.name, filter, query, order.name)) }
    LaunchedEffect(shelf, filter, query, order) {
        val selection = listOf(shelf.name, filter, query, order.name)
        if (selection != previousSelection) grid.scrollToItem(0)
        previousSelection = selection
    }
    val colors = MaterialTheme.colorScheme
    val busy = progress ?: if (creatingPdf) "Making PDF…" else null
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = colors.background,
        topBar = {
            LibraryHeader(home, folder?.name, searching, query, { query = it }, { searching = true },
                { closeSearch() }, { navController.popBackStack() }, { navController.navigate(NavRoutes.Settings) })
        },
        bottomBar = {
            if (!searching) LibraryActions(busy, { newFolder = true }, { add = true })
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).wrapContentWidth(Alignment.CenterHorizontally)
            .widthIn(max = 1120.dp).fillMaxWidth()) {
            if (home && !searching) {
                TabRow(selectedTabIndex = shelf.ordinal, containerColor = colors.background,
                    contentColor = colors.primary, modifier = Modifier.padding(horizontal = 18.dp)) {
                    Shelf.entries.forEach { item ->
                        Tab(selected = shelf == item, onClick = { selectShelf(item) },
                            unselectedContentColor = colors.onSurfaceVariant,
                            text = { Text(item.title, style = MaterialTheme.typography.titleSmall) })
                    }
                }
            }
            if (groups.size > 1 || filter != "All") {
                LazyRow(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(groups, key = { it }) { group ->
                        FilterChip(selected = filter == group, onClick = { filter = group },
                            label = { Text(group) }, shape = RoundedCornerShape(24.dp))
                    }
                }
            }
            LazyVerticalGrid(columns = GridCells.Adaptive(305.dp), state = grid,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                modifier = Modifier.fillMaxSize()) {
                if (visibleFolders.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) { SectionHeading("Folders", visibleFolders.size) }
                    items(visibleFolders, key = { "folder-${it.id}" }) { entry ->
                        val parent = if (searching || filter == "Folders") allFolders[entry.parentFolderId]?.name else null
                        VaultFolderRow(entry, parent, { navController.navigate("${NavRoutes.Folder}/${entry.id}") },
                            { renameFolder = entry }, { deleteFolder = entry })
                    }
                }
                if (visibleFiles.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        val title = when {
                            searching -> "Files found"
                            shelf == Shelf.Recent -> "Recently modified"
                            shelf == Shelf.Starred -> "Starred files"
                            else -> "Files"
                        }
                        SectionHeading(title, visibleFiles.size) {
                            if (shelf != Shelf.Recent) SortButton(order) { order = it }
                        }
                    }
                    items(visibleFiles, key = { "file-${it.id}" }) { doc ->
                        VaultDocumentRow(doc, doc.starKey in stars, allFolders[doc.folderId]?.name.takeIf { home },
                            { navController.navigate("${NavRoutes.Document}/${doc.id}") },
                            { viewModel.toggleStar(doc) }, { renameFile = doc }, { deleteFile = doc })
                    }
                }
                if (visibleFiles.isEmpty() && visibleFolders.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        when {
                            searching || filter != "All" -> LibraryEmpty("No matches", "Try another name, note or file type.",
                                "Clear search") { closeSearch() }
                            shelf == Shelf.Starred -> LibraryEmpty("Keep favourites close",
                                "Tap the star beside a file to find it here.", "Browse files") { selectShelf(Shelf.Browse) }
                            else -> FirstImport(home, busy == null, { pickFiles() }, { pickPhotos() }, { makePdf() })
                        }
                    }
                }
                if (home && shelf == Shelf.Browse && !searching && filter == "All") {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.padding(horizontal = 8.dp, vertical = 12.dp)) { ReleaseAlertSetting(firstRun = true) }
                    }
                }
            }
        }
    }
    if (add) ModalBottomSheet(onDismissRequest = { add = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = colors.surface) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
            Text("Add files", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 12.dp))
            ImportOptions({ add = false; pickFiles() }, { add = false; pickPhotos() }, { add = false; makePdf() })
        }
    }
    if (newFolder) RenameDialog("Create folder", "", { viewModel.createFolder(it); newFolder = false }, { newFolder = false })
    renameFolder?.let { target ->
        RenameDialog("Rename folder", target.name, { viewModel.renameFolder(target.id, it); renameFolder = null }, { renameFolder = null })
    }
    renameFile?.let { target ->
        RenameDialog("Rename file", target.name, { viewModel.renameDocument(target.id, it); renameFile = null }, { renameFile = null })
    }
    deleteFolder?.let { target ->
        ConfirmDeleteDialog("Delete ${target.name}?", "This deletes the folder and all its files and subfolders.",
            { viewModel.deleteFolder(target.id); deleteFolder = null }, { deleteFolder = null })
    }
    deleteFile?.let { target ->
        ConfirmDeleteDialog("Delete file?", "Permanently delete ${target.name} from your vault?",
            { viewModel.deleteDocument(target.id); deleteFile = null }, { deleteFile = null })
    }
    update?.let { info ->
        AlertDialog(onDismissRequest = { if (download == null) viewModel.dismissUpdateDialog() },
            title = { Text("Update to ${info.versionName}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(info.notes.ifBlank { "A new version is ready." })
                    download?.let { LinearProgressIndicator(progress = { it / 100f }, modifier = Modifier.fillMaxWidth()) }
                }
            },
            confirmButton = { Button({ viewModel.downloadAndInstall(context, info.apkUrl) }, enabled = download == null) {
                Text(download?.let { "Downloading $it%" } ?: "Download update")
            } },
            dismissButton = { TextButton({ viewModel.dismissUpdateDialog() }, enabled = download == null) { Text("Later") } })
    }
}

@Composable
private fun LibraryHeader(home: Boolean, name: String?, searching: Boolean, query: String,
    onQuery: (String) -> Unit, onSearch: () -> Unit, onClose: () -> Unit, back: () -> Unit, settings: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    Row(Modifier.fillMaxWidth().statusBarsPadding().wrapContentWidth(Alignment.CenterHorizontally)
        .widthIn(max = 1120.dp).fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (searching) {
            val requester = remember { FocusRequester() }
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Close search") }
            TextField(query, onQuery, singleLine = true, placeholder = { Text("Search names and notes") },
                modifier = Modifier.weight(1f).focusRequester(requester), shape = RoundedCornerShape(22.dp),
                colors = TextFieldDefaults.colors(focusedContainerColor = colors.surface, unfocusedContainerColor = colors.surface,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                trailingIcon = { if (query.isNotEmpty()) IconButton({ onQuery("") }) { Icon(Icons.Default.Clear, "Clear query") } })
            LaunchedEffect(Unit) { requester.requestFocus() }
        } else {
            if (!home) IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            else Image(androidx.compose.ui.res.painterResource(com.mydocvault.R.mipmap.ic_launcher_foreground),
                null, Modifier.size(52.dp))
            Text(if (home) "MyDocuVault" else name ?: "Folder", style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f).semantics { heading() }, maxLines = 2, overflow = TextOverflow.Ellipsis)
            IconButton(onSearch) { Icon(Icons.Default.Search, "Search") }
            if (home) IconButton(settings) { Icon(Icons.Default.Settings, "Settings") }
        }
    }
}

@Composable
private fun SortButton(order: Order, onOrder: (Order) -> Unit) {
    var show by remember { mutableStateOf(false) }
    Box {
        TextButton({ show = true }) {
            Icon(Icons.Default.Sort, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(order.label)
        }
        DropdownMenu(show, { show = false }) {
            Order.entries.forEach { item ->
                DropdownMenuItem(text = { Text(item.label) }, trailingIcon = {
                    if (item == order) Icon(Icons.Default.Check, "Selected")
                }, onClick = { onOrder(item); show = false })
            }
        }
    }
}
