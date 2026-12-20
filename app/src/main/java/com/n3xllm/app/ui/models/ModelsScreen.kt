package com.n3xllm.app.ui.models

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.n3xllm.app.data.download.DownloadStatus
import com.n3xllm.app.data.local.LocalModelEntity
import com.n3xllm.app.data.local.RemoteProviderEntity
import com.n3xllm.app.data.model.BackendType
import com.n3xllm.app.data.model.CuratedModel
import com.n3xllm.app.data.model.RemoteProviderType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelsScreen(
    viewModel: ModelsViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) }
    var showCustomUrlDialog by remember { mutableStateOf(false) }
    var editingProvider by remember { mutableStateOf<RemoteProviderEntity?>(null) }
    var showNewProviderDialog by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importLocalGguf(uri)
        }
    }

    LaunchedEffect(state.importMessage) {
        state.importMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearImportMessage()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Models & Providers") },
                actions = {
                    if (selectedTab == 1) {
                        IconButton(onClick = {
                            viewModel.clearFetchedRemoteModels()
                            showNewProviderDialog = true
                        }) {
                            Icon(Icons.Default.Add, contentDescription = "Add Provider")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("On-Device (GGUF)") }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Remote APIs") }
                )
            }

            if (selectedTab == 0) {
                LocalModelsTab(
                    state = state,
                    onImportFile = { filePickerLauncher.launch(arrayOf("*/*")) },
                    onCustomUrl = { showCustomUrlDialog = true },
                    onSelectModel = { viewModel.selectLocalModel(it) },
                    onUnload = { viewModel.unloadLocalModel() },
                    onDeleteModel = { viewModel.deleteLocalModel(it) },
                    onDownload = { viewModel.downloadModel(it) },
                    onPauseDownload = { viewModel.pauseDownload(it) },
                    onCancelDownload = { id, file -> viewModel.cancelDownload(id, file) },
                    onDismissError = { viewModel.dismissDownloadError(it) },
                    onSearchHf = { viewModel.searchHuggingFace(it) },
                    onOpenHfRepo = { viewModel.loadHuggingFaceFiles(it) },
                    onClearHfRepo = { viewModel.clearHuggingFaceSelection() }
                )
            } else {
                RemoteProvidersTab(
                    state = state,
                    onSelect = { viewModel.selectRemoteProvider(it) },
                    onEdit = {
                        viewModel.clearFetchedRemoteModels()
                        editingProvider = it
                    },
                    onTest = { viewModel.testRemoteProvider(it) },
                    onDelete = { viewModel.deleteRemoteProvider(it) },
                    onAdd = {
                        viewModel.clearFetchedRemoteModels()
                        showNewProviderDialog = true
                    }
                )
            }
        }
    }

    if (showCustomUrlDialog) {
        CustomGgufUrlDialog(
            onDismiss = { showCustomUrlDialog = false },
            onDownload = { name, url ->
                viewModel.downloadCustomModel(name, url)
                showCustomUrlDialog = false
            }
        )
    }

    if (showNewProviderDialog || editingProvider != null) {
        val current = editingProvider
        ProviderEditorDialog(
            existing = current,
            hasSavedKey = current != null && state.providerHasSavedKey.contains(current.id),
            fetchedModels = state.fetchedRemoteModels,
            fetchingModels = state.fetchingRemoteModels,
            fetchError = state.fetchRemoteModelsError,
            onFetchModels = { type, baseUrl, apiKey ->
                viewModel.fetchModelsForDraft(current?.id, type, baseUrl, apiKey)
            },
            onDismiss = {
                showNewProviderDialog = false
                editingProvider = null
                viewModel.clearFetchedRemoteModels()
            },
            onSave = { name, type, baseUrl, apiKey, modelId ->
                viewModel.saveRemoteProvider(
                    existingId = current?.id,
                    name = name,
                    type = type,
                    baseUrl = baseUrl,
                    apiKeyInput = apiKey,
                    modelId = modelId
                )
                showNewProviderDialog = false
                editingProvider = null
                viewModel.clearFetchedRemoteModels()
            }
        )
    }
}

@Composable
private fun LocalModelsTab(
    state: ModelsUiState,
    onImportFile: () -> Unit,
    onCustomUrl: () -> Unit,
    onSelectModel: (LocalModelEntity) -> Unit,
    onUnload: () -> Unit,
    onDeleteModel: (LocalModelEntity) -> Unit,
    onDownload: (CuratedModel) -> Unit,
    onPauseDownload: (String) -> Unit,
    onCancelDownload: (String, String?) -> Unit,
    onDismissError: (String) -> Unit,
    onSearchHf: (String) -> Unit,
    onOpenHfRepo: (String) -> Unit,
    onClearHfRepo: () -> Unit
) {
    var hfQuery by remember { mutableStateOf("") }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "Free storage: ${formatBytes(state.availableStorageBytes)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onImportFile,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import .gguf")
                }
                OutlinedButton(
                    onClick = onCustomUrl,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Custom URL")
                }
            }
        }

        if (state.localModels.isNotEmpty()) {
            item {
                Text(
                    text = "Downloaded Models",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            items(state.localModels, key = { it.id }) { model ->
                val isActive = state.activeBackend == BackendType.LOCAL && state.activeLocalModelId == model.id
                val isLoaded = state.loadedLocalModelPath == model.filePath
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isActive) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                        }
                    )
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(model.name, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${model.parameterSize} • ${model.quantization} • ${formatBytes(model.sizeBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (isActive) {
                                Icon(Icons.Default.CheckCircle, contentDescription = "Active", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onSelectModel(model) },
                                enabled = !isActive
                            ) {
                                Text(if (isActive) "Active" else "Use Model")
                            }
                            if (isLoaded) {
                                OutlinedButton(onClick = onUnload) {
                                    Text("Unload RAM")
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = { onDeleteModel(model) }) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete")
                            }
                        }
                    }
                }
            }
        }

        // Live Hugging Face Hub GGUF Search
        item {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Search Hugging Face (GGUF)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = hfQuery,
                    onValueChange = { hfQuery = it },
                    placeholder = { Text("e.g. Qwen3 1.7B, Llama 3.2, DeepSeek") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = { onSearchHf(hfQuery) },
                    enabled = hfQuery.isNotBlank() && !state.hfSearchLoading
                ) {
                    Icon(Icons.Default.Search, contentDescription = "Search")
                }
            }
            if (state.hfSearchLoading) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            state.hfSearchError?.let { err ->
                Spacer(Modifier.height(4.dp))
                Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }

        if (state.hfSelectedRepoId != null) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = state.hfSelectedRepoId,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onClearHfRepo) { Text("Back to results") }
                }
            }
            items(state.hfSelectedRepoFiles, key = { "${it.repoId}/${it.fileName}" }) { file ->
                val curated = file.toCuratedModel()
                ModelCatalogCard(
                    model = curated,
                    downloaded = state.localModels.any { it.id == curated.id },
                    status = state.downloads[curated.id],
                    onDownload = { onDownload(curated) },
                    onPause = { onPauseDownload(curated.id) },
                    onCancel = { onCancelDownload(curated.id, curated.fileName) },
                    onDismissError = { onDismissError(curated.id) }
                )
            }
        } else if (state.hfSearchResults.isNotEmpty()) {
            items(state.hfSearchResults, key = { it.id }) { repo ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenHfRepo(repo.id) },
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(repo.id, fontWeight = FontWeight.Medium)
                            Text(
                                "${repo.downloads} downloads • ${repo.likes} likes",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { onOpenHfRepo(repo.id) }) { Text("Files") }
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Curated GGUF Catalog (Hugging Face)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }

        items(state.curatedModels, key = { it.id }) { curated ->
            ModelCatalogCard(
                model = curated,
                downloaded = state.localModels.any { it.id == curated.id },
                status = state.downloads[curated.id],
                onDownload = { onDownload(curated) },
                onPause = { onPauseDownload(curated.id) },
                onCancel = { onCancelDownload(curated.id, curated.fileName) },
                onDismissError = { onDismissError(curated.id) }
            )
        }
    }
}

@Composable
private fun ModelCatalogCard(
    model: CuratedModel,
    downloaded: Boolean,
    status: DownloadStatus?,
    onDownload: () -> Unit,
    onPause: () -> Unit,
    onCancel: () -> Unit,
    onDismissError: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(model.name, fontWeight = FontWeight.SemiBold)
            Text(
                "${model.parameterSize} • ${model.quantization} • ~${formatBytes(model.estimatedSizeBytes)} • ${model.recommendedRamGb}GB+ RAM",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                model.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))

            when (status) {
                is DownloadStatus.Downloading -> {
                    LinearProgressIndicator(
                        progress = { status.progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${formatBytes(status.bytesRead)} / ${formatBytes(status.totalBytes)} (${(status.progress * 100).toInt()}%)",
                            style = MaterialTheme.typography.labelSmall
                        )
                        Row {
                            IconButton(onClick = onPause, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.Pause, contentDescription = "Pause", modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = onCancel, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Cancel", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                is DownloadStatus.Paused -> {
                    LinearProgressIndicator(
                        progress = { status.progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Paused • ${formatBytes(status.bytesRead)} / ${formatBytes(status.totalBytes)}",
                            style = MaterialTheme.typography.labelSmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Button(onClick = onDownload) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Resume")
                            }
                            TextButton(onClick = onCancel) { Text("Cancel") }
                        }
                    }
                }
                is DownloadStatus.Failed -> {
                    Text(
                        "Error: ${status.error}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onDownload) { Text("Retry") }
                        TextButton(onClick = onDismissError) { Text("Dismiss") }
                    }
                }
                null -> {
                    if (downloaded) {
                        Text(
                            "✓ Downloaded",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Button(onClick = onDownload) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Download")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoteProvidersTab(
    state: ModelsUiState,
    onSelect: (RemoteProviderEntity) -> Unit,
    onEdit: (RemoteProviderEntity) -> Unit,
    onTest: (RemoteProviderEntity) -> Unit,
    onDelete: (RemoteProviderEntity) -> Unit,
    onAdd: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    Icons.Default.Lock,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "API keys are encrypted in Android Keystore",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onAdd,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add Remote / Ollama Endpoint")
            }
        }

        items(state.remoteProviders, key = { it.id }) { provider ->
            val isActive = state.activeBackend == BackendType.REMOTE && state.activeRemoteProviderId == provider.id
            val testStatus = state.testStatusByProviderId[provider.id]
            val hasKey = state.providerHasSavedKey.contains(provider.id)

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (isActive) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                    }
                )
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(provider.name, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${provider.providerType.displayName} • ${provider.modelId}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                buildString {
                                    append(provider.baseUrl)
                                    if (hasKey) append(" • Key stored securely")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isActive) {
                            Icon(Icons.Default.CheckCircle, contentDescription = "Active", tint = MaterialTheme.colorScheme.primary)
                        }
                    }

                    if (testStatus != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = testStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (testStatus.startsWith("✓")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onSelect(provider) },
                            enabled = !isActive
                        ) {
                            Text(if (isActive) "Active" else "Use")
                        }
                        OutlinedButton(onClick = { onTest(provider) }) {
                            Text("Test")
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { onEdit(provider) }) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit")
                        }
                        IconButton(onClick = { onDelete(provider) }) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Delete")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomGgufUrlDialog(
    onDismiss: () -> Unit,
    onDownload: (String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Download GGUF from URL") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Display Name (optional)") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Direct .gguf URL (Hugging Face)") },
                    placeholder = { Text("https://huggingface.co/.../model.gguf") }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onDownload(name, url) },
                enabled = url.startsWith("http", ignoreCase = true)
            ) {
                Text("Download")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProviderEditorDialog(
    existing: RemoteProviderEntity?,
    hasSavedKey: Boolean,
    fetchedModels: List<String>,
    fetchingModels: Boolean,
    fetchError: String?,
    onFetchModels: (RemoteProviderType, String, String) -> Unit,
    onDismiss: () -> Unit,
    onSave: (String, RemoteProviderType, String, String, String) -> Unit
) {
    var selectedType by remember { mutableStateOf(existing?.providerType ?: RemoteProviderType.OPENAI_COMPATIBLE) }
    var name by remember { mutableStateOf(existing?.name ?: selectedType.displayName) }
    var baseUrl by remember { mutableStateOf(existing?.baseUrl ?: selectedType.defaultBaseUrl) }
    var apiKey by remember { mutableStateOf("") }
    var modelId by remember { mutableStateOf(existing?.modelId ?: selectedType.defaultModel) }
    var typeMenuExpanded by remember { mutableStateOf(false) }
    var modelMenuExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Remote Provider" else "Edit Provider") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ExposedDropdownMenuBox(
                    expanded = typeMenuExpanded,
                    onExpandedChange = { typeMenuExpanded = !typeMenuExpanded }
                ) {
                    OutlinedTextField(
                        value = selectedType.displayName,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("API Format") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = typeMenuExpanded) },
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = typeMenuExpanded,
                        onDismissRequest = { typeMenuExpanded = false }
                    ) {
                        RemoteProviderType.entries.forEach { type ->
                            DropdownMenuItem(
                                text = { Text(type.displayName) },
                                onClick = {
                                    selectedType = type
                                    if (existing == null) {
                                        name = type.displayName
                                        baseUrl = type.defaultBaseUrl
                                        modelId = type.defaultModel
                                    }
                                    typeMenuExpanded = false
                                }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Label") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Base URL") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = {
                        Text(if (hasSavedKey) "API Key (leave blank to keep saved)" else "API Key (blank for Ollama)")
                    },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ExposedDropdownMenuBox(
                        expanded = modelMenuExpanded && fetchedModels.isNotEmpty(),
                        onExpandedChange = { if (fetchedModels.isNotEmpty()) modelMenuExpanded = !modelMenuExpanded },
                        modifier = Modifier.weight(1f)
                    ) {
                        OutlinedTextField(
                            value = modelId,
                            onValueChange = { modelId = it },
                            label = { Text("Model ID") },
                            singleLine = true,
                            trailingIcon = {
                                if (fetchedModels.isNotEmpty()) {
                                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = modelMenuExpanded)
                                }
                            },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryEditable)
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = modelMenuExpanded && fetchedModels.isNotEmpty(),
                            onDismissRequest = { modelMenuExpanded = false }
                        ) {
                            fetchedModels.forEach { m ->
                                DropdownMenuItem(
                                    text = { Text(m) },
                                    onClick = {
                                        modelId = m
                                        modelMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = { onFetchModels(selectedType, baseUrl, apiKey) },
                        enabled = !fetchingModels && baseUrl.isNotBlank()
                    ) {
                        if (fetchingModels) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = "Fetch available models")
                        }
                    }
                }
                fetchError?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, selectedType, baseUrl, apiKey, modelId) },
                enabled = name.isNotBlank() && baseUrl.isNotBlank() && modelId.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    return if (gb >= 1.0) "%.2f GB".format(gb) else "%.0f MB".format(bytes / (1024.0 * 1024.0))
}
