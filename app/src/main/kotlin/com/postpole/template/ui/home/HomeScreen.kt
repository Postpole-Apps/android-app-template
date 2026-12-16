package com.postpole.template.ui.home

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Column
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.postpole.core.prompt.ui.ProPromptCard
import com.postpole.core.review.launchInAppReview
import com.postpole.template.prompt.contentFor
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.remember
import kotlinx.coroutines.launch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.postpole.template.R
import com.postpole.template.data.BackupRepository
import com.postpole.template.data.Item

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenSettings: () -> Unit,
    onOpenPro: (trigger: String?) -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    val prompt by viewModel.activePrompt.collectAsStateWithLifecycle()
    val price by viewModel.price.collectAsStateWithLifecycle()
    val activity = LocalContext.current.findActivity()
    // Home is a rest point: entering or re-entering it asks the coordinator, which only acts after a save.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onHomeRestPoint() }
    LaunchedEffect(viewModel, activity) {
        viewModel.reviewRequests.collect { activity?.let { launchInAppReview(it) } }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    LaunchedEffect(viewModel, snackbarHostState) {
        viewModel.events.collect { event ->
            when (event) {
                is HomeEvent.Deleted -> {
                    // A new delete replaces the visible snackbar; only the latest is undoable.
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch {
                        val result = snackbarHostState.showSnackbar(
                            message = context.getString(R.string.item_deleted, event.item.title),
                            actionLabel = context.getString(R.string.undo),
                            duration = SnackbarDuration.Long,
                        )
                        if (result == SnackbarResult.ActionPerformed) viewModel.undoDelete(event.item)
                    }
                }
            }
        }
    }

    val hasError by viewModel.hasError.collectAsStateWithLifecycle()
    LaunchedEffect(hasError) {
        if (hasError) {
            // Consume first so the message cannot reappear after rotation.
            viewModel.onErrorShown()
            snackbarHostState.showSnackbar(context.getString(R.string.error_generic))
        }
    }

    HomeContent(
        items = items,
        snackbarHostState = snackbarHostState,
        onDeleteItem = viewModel::deleteItem,
        onRenameItem = viewModel::renameItem,
        onOpenSettings = onOpenSettings,
        onOpenPro = { onOpenPro(null) },
        onAddItem = viewModel::addItem,
        promptCard = prompt?.let { active ->
            {
                ProPromptCard(
                    content = contentFor(active.trigger),
                    price = price,
                    onSeePro = { onOpenPro(viewModel.onPromptCta(active)) },
                    onDismiss = { viewModel.onPromptDismissed(active, it) },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeContent(
    items: List<Item>,
    onOpenSettings: () -> Unit,
    onOpenPro: () -> Unit,
    onAddItem: (String) -> Unit,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onDeleteItem: (Item) -> Unit = {},
    onRenameItem: (Item, String) -> Unit = { _, _ -> },
    promptCard: (@Composable () -> Unit)? = null,
) {
    var showDialog by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    val editLabel = stringResource(R.string.edit_item_action)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    TextButton(onClick = onOpenPro) { Text(stringResource(R.string.nav_pro)) }
                    TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.nav_settings)) }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            FloatingActionButton(onClick = { showDialog = true }) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.add_item))
            }
        },
    ) { padding ->
        if (items.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                promptCard?.invoke()
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.empty_items))
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(bottom = 88.dp),
            ) {
                // The card slot: a list header that scrolls with the list and never covers content.
                if (promptCard != null) item(key = "pro_prompt_card") { promptCard() }
                items(items, key = { it.id }) { item ->
                    ListItem(
                        modifier = Modifier.clickable(onClickLabel = editLabel) { editingId = item.id },
                        headlineContent = { Text(item.title) },
                        trailingContent = {
                            IconButton(
                                onClick = { onDeleteItem(item) },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = stringResource(R.string.item_delete_cd, item.title),
                                )
                            }
                        },
                    )
                }
            }
        }
    }

    if (showDialog) {
        AddItemDialog(
            onDismiss = { showDialog = false },
            onConfirm = {
                onAddItem(it)
                showDialog = false
            },
        )
    }

    // Only the id is saved across rotation; the item is looked up again so a deleted row closes the dialog.
    val editing = editingId?.let { id -> items.firstOrNull { it.id == id } }
    if (editing != null) {
        EditItemDialog(
            initialTitle = editing.title,
            onDismiss = { editingId = null },
            onConfirm = {
                onRenameItem(editing, it)
                editingId = null
            },
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** The length counter appears once the title is within 50 characters of the limit. */
private const val TITLE_COUNTER_THRESHOLD = BackupRepository.MAX_TITLE_CHARS - 50

@Composable
internal fun AddItemDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    ItemTitleDialog(
        dialogTitle = stringResource(R.string.add_item),
        confirmLabel = stringResource(R.string.add),
        initialTitle = "",
        onDismiss = onDismiss,
        onConfirm = onConfirm,
    )
}

/** The same title dialog as Add, prefilled with the item's current title. */
@Composable
internal fun EditItemDialog(initialTitle: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    ItemTitleDialog(
        dialogTitle = stringResource(R.string.edit_item),
        confirmLabel = stringResource(R.string.save),
        initialTitle = initialTitle,
        onDismiss = onDismiss,
        onConfirm = onConfirm,
    )
}

@Composable
private fun ItemTitleDialog(
    dialogTitle: String,
    confirmLabel: String,
    initialTitle: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var title by rememberSaveable { mutableStateOf(initialTitle) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(dialogTitle) },
        text = {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(BackupRepository.MAX_TITLE_CHARS) },
                label = { Text(stringResource(R.string.add_item_title_label)) },
                singleLine = true,
                supportingText = if (title.length >= TITLE_COUNTER_THRESHOLD) {
                    { Text(stringResource(R.string.add_item_title_counter, title.length, BackupRepository.MAX_TITLE_CHARS)) }
                } else {
                    null
                },
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(title) }, enabled = title.isNotBlank()) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
