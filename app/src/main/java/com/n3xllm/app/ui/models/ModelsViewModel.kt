package com.n3xllm.app.ui.models

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.n3xllm.app.AppContainer
import com.n3xllm.app.data.download.DownloadStatus
import com.n3xllm.app.data.download.HfGgufFile
import com.n3xllm.app.data.download.HfModelSummary
import com.n3xllm.app.data.download.HuggingFaceRepository
import com.n3xllm.app.data.local.LocalModelEntity
import com.n3xllm.app.data.local.RemoteProviderEntity
import com.n3xllm.app.data.model.BackendType
import com.n3xllm.app.data.model.CuratedModel
import com.n3xllm.app.data.model.CuratedModelCatalog
import com.n3xllm.app.data.model.RemoteProviderType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ModelsUiState(
    val localModels: List<LocalModelEntity> = emptyList(),
    val curatedModels: List<CuratedModel> = CuratedModelCatalog.models,
    val downloads: Map<String, DownloadStatus> = emptyMap(),
    val remoteProviders: List<RemoteProviderEntity> = emptyList(),
    val activeBackend: BackendType = BackendType.REMOTE,
    val activeLocalModelId: String? = null,
    val activeRemoteProviderId: Long? = null,
    val loadedLocalModelPath: String? = null,
    val testStatusByProviderId: Map<Long, String> = emptyMap(),
    val importMessage: String? = null,
    val availableStorageBytes: Long = 0L,
    val hfSearchResults: List<HfModelSummary> = emptyList(),
    val hfSearchLoading: Boolean = false,
    val hfSearchError: String? = null,
    val hfSelectedRepoFiles: List<HfGgufFile> = emptyList(),
    val hfSelectedRepoId: String? = null,
    val fetchedRemoteModels: List<String> = emptyList(),
    val fetchingRemoteModels: Boolean = false,
    val fetchRemoteModelsError: String? = null,
    val providerHasSavedKey: Set<Long> = emptySet()
)

class ModelsViewModel(
    private val container: AppContainer,
    private val hfRepository: HuggingFaceRepository = HuggingFaceRepository()
) : ViewModel() {
    private val _testStatuses = MutableStateFlow<Map<Long, String>>(emptyMap())
    private val _importMessage = MutableStateFlow<String?>(null)
    private val _hfResults = MutableStateFlow<List<HfModelSummary>>(emptyList())
    private val _hfLoading = MutableStateFlow(false)
    private val _hfError = MutableStateFlow<String?>(null)
    private val _hfRepoFiles = MutableStateFlow<List<HfGgufFile>>(emptyList())
    private val _hfRepoId = MutableStateFlow<String?>(null)
    private val _fetchedModels = MutableStateFlow<List<String>>(emptyList())
    private val _fetchingModels = MutableStateFlow(false)
    private val _fetchModelsError = MutableStateFlow<String?>(null)

    private data class HfState(
        val results: List<HfModelSummary>,
        val loading: Boolean,
        val error: String?,
        val files: List<HfGgufFile>,
        val repoId: String?
    )

    private data class RemoteFetchState(
        val models: List<String>,
        val loading: Boolean,
        val error: String?
    )

    private val hfStateFlow = combine(_hfResults, _hfLoading, _hfError, _hfRepoFiles, _hfRepoId) { r, l, e, f, id ->
        HfState(r, l, e, f, id)
    }

    private val remoteFetchFlow = combine(_fetchedModels, _fetchingModels, _fetchModelsError) { m, l, e ->
        RemoteFetchState(m, l, e)
    }

    private val baseFlow = combine(
        container.localModelDao.observeAll(),
        container.downloadManager.downloads,
        container.remoteProviderDao.observeAll(),
        container.settingsRepository.settingsFlow,
        container.inferenceManager.localEngine.loadedModelPath
    ) { locals, downloads, remotes, settings, loadedPath ->
        val savedKeyIds = remotes.filter { container.apiKeyStore.hasApiKey(it.id) || it.apiKey.isNotBlank() }
            .map { it.id }.toSet()
        ModelsUiState(
            localModels = locals,
            downloads = downloads,
            remoteProviders = remotes,
            activeBackend = settings.activeBackend,
            activeLocalModelId = settings.activeLocalModelId,
            activeRemoteProviderId = settings.activeRemoteProviderId,
            loadedLocalModelPath = loadedPath,
            availableStorageBytes = container.downloadManager.getAvailableStorageBytes(),
            providerHasSavedKey = savedKeyIds
        )
    }

    val uiState: StateFlow<ModelsUiState> = combine(
        baseFlow,
        _testStatuses,
        _importMessage,
        hfStateFlow,
        remoteFetchFlow
    ) { base, tests, importMsg, hf, rf ->
        base.copy(
            testStatusByProviderId = tests,
            importMessage = importMsg,
            hfSearchResults = hf.results,
            hfSearchLoading = hf.loading,
            hfSearchError = hf.error,
            hfSelectedRepoFiles = hf.files,
            hfSelectedRepoId = hf.repoId,
            fetchedRemoteModels = rf.models,
            fetchingRemoteModels = rf.loading,
            fetchRemoteModelsError = rf.error
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ModelsUiState()
    )

    fun downloadModel(model: CuratedModel) {
        container.downloadManager.startDownload(model)
    }

    fun downloadCustomModel(name: String, url: String) {
        container.downloadManager.startCustomDownload(name, url)
    }

    fun pauseDownload(modelId: String) {
        container.downloadManager.pauseDownload(modelId)
    }

    fun cancelDownload(modelId: String, fileName: String? = null) {
        container.downloadManager.cancelDownload(modelId, fileName)
    }

    fun dismissDownloadError(modelId: String) {
        container.downloadManager.dismissError(modelId)
    }

    fun searchHuggingFace(query: String) {
        if (query.isBlank()) return
        viewModelScope.launch {
            _hfLoading.value = true
            _hfError.value = null
            _hfRepoId.value = null
            _hfRepoFiles.value = emptyList()
            val res = hfRepository.searchGgufModels(query)
            res.fold(
                onSuccess = { _hfResults.value = it },
                onFailure = { _hfError.value = it.message ?: "Search failed" }
            )
            _hfLoading.value = false
        }
    }

    fun loadHuggingFaceFiles(repoId: String) {
        viewModelScope.launch {
            _hfLoading.value = true
            _hfError.value = null
            _hfRepoId.value = repoId
            val res = hfRepository.listGgufFiles(repoId)
            res.fold(
                onSuccess = { _hfRepoFiles.value = it },
                onFailure = { _hfError.value = it.message ?: "Failed to list GGUF files" }
            )
            _hfLoading.value = false
        }
    }

    fun clearHuggingFaceSelection() {
        _hfRepoId.value = null
        _hfRepoFiles.value = emptyList()
    }

    fun importLocalGguf(uri: Uri) {
        viewModelScope.launch {
            _importMessage.value = "Importing GGUF file…"
            val res = container.downloadManager.importLocalFile(uri)
            _importMessage.value = res.fold(
                onSuccess = {
                    container.settingsRepository.setActiveLocalModel(it.id)
                    "Imported ${it.name}"
                },
                onFailure = { "Import failed: ${it.message}" }
            )
        }
    }

    fun clearImportMessage() {
        _importMessage.value = null
    }

    fun selectLocalModel(model: LocalModelEntity) {
        viewModelScope.launch {
            container.settingsRepository.setActiveLocalModel(model.id)
        }
    }

    fun unloadLocalModel() {
        container.inferenceManager.localEngine.unloadModel()
    }

    fun deleteLocalModel(model: LocalModelEntity) {
        viewModelScope.launch {
            if (container.inferenceManager.localEngine.loadedModelPath.value == model.filePath) {
                container.inferenceManager.localEngine.unloadModel()
            }
            container.downloadManager.deleteModel(model)
        }
    }

    fun selectRemoteProvider(provider: RemoteProviderEntity) {
        viewModelScope.launch {
            container.settingsRepository.setActiveRemoteProvider(provider.id)
        }
    }

    fun saveRemoteProvider(
        existingId: Long?,
        name: String,
        type: RemoteProviderType,
        baseUrl: String,
        apiKeyInput: String,
        modelId: String
    ) {
        viewModelScope.launch {
            // Never store plaintext API keys inside Room
            val savedId = container.remoteProviderDao.upsert(
                RemoteProviderEntity(
                    id = existingId ?: 0L,
                    name = name.trim(),
                    providerType = type,
                    baseUrl = baseUrl.trim(),
                    apiKey = "",
                    modelId = modelId.trim()
                )
            )
            val actualId = if (existingId != null && existingId != 0L) existingId else savedId
            if (apiKeyInput.isNotBlank()) {
                container.apiKeyStore.saveApiKey(actualId, apiKeyInput.trim())
            }
            if (existingId == null) {
                container.settingsRepository.setActiveRemoteProvider(actualId)
            }
        }
    }

    fun deleteRemoteProvider(provider: RemoteProviderEntity) {
        viewModelScope.launch {
            container.apiKeyStore.deleteApiKey(provider.id)
            container.remoteProviderDao.delete(provider)
        }
    }

    fun testRemoteProvider(provider: RemoteProviderEntity) {
        viewModelScope.launch {
            _testStatuses.update { it + (provider.id to "Testing…") }
            val decrypted = container.withDecryptedApiKey(provider)
            val res = container.inferenceManager.remoteEngine.testConnection(decrypted)
            val msg = res.fold(
                onSuccess = { "✓ $it" },
                onFailure = { "✗ ${it.message ?: "Connection failed"}" }
            )
            _testStatuses.update { it + (provider.id to msg) }
        }
    }

    fun fetchModelsForDraft(
        existingId: Long?,
        type: RemoteProviderType,
        baseUrl: String,
        apiKeyInput: String
    ) {
        viewModelScope.launch {
            _fetchingModels.value = true
            _fetchModelsError.value = null
            _fetchedModels.value = emptyList()
            val resolvedKey = apiKeyInput.trim().ifEmpty {
                if (existingId != null) container.apiKeyStore.getApiKey(existingId) else ""
            }
            val draft = RemoteProviderEntity(
                id = existingId ?: 0L,
                name = "",
                providerType = type,
                baseUrl = baseUrl.trim(),
                apiKey = resolvedKey,
                modelId = ""
            )
            val res = container.inferenceManager.remoteEngine.fetchModels(draft)
            res.fold(
                onSuccess = { _fetchedModels.value = it },
                onFailure = { _fetchModelsError.value = it.message ?: "Failed to fetch models" }
            )
            _fetchingModels.value = false
        }
    }

    fun clearFetchedRemoteModels() {
        _fetchedModels.value = emptyList()
        _fetchModelsError.value = null
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ModelsViewModel(container) as T
        }
    }
}
