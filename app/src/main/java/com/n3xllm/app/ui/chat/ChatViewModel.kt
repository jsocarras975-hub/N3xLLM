package com.n3xllm.app.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.n3xllm.app.AppContainer
import com.n3xllm.app.data.local.ConversationEntity
import com.n3xllm.app.data.local.LocalModelEntity
import com.n3xllm.app.data.local.MessageEntity
import com.n3xllm.app.data.local.PersonaEntity
import com.n3xllm.app.data.local.RemoteProviderEntity
import com.n3xllm.app.data.model.BackendType
import com.n3xllm.app.data.model.MessageRole
import com.n3xllm.app.data.model.StreamChunk
import com.n3xllm.app.data.preferences.AppSettings
import com.n3xllm.app.data.tools.DocumentRagHelper
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ChatUiState(
    val conversations: List<ConversationEntity> = emptyList(),
    val filteredConversations: List<ConversationEntity> = emptyList(),
    val searchQuery: String = "",
    val activeConversationId: Long? = null,
    val activeConversationTitle: String = "N3xLLM",
    val activeConversationSystemPrompt: String? = null,
    val messages: List<MessageEntity> = emptyList(),
    val isGenerating: Boolean = false,
    val isSearchingWeb: Boolean = false,
    val streamingContent: String = "",
    val liveTokensPerSecond: Float = 0f,
    val estimatedContextTokens: Int = 0,
    val contextWindowLimit: Int = 4096,
    val webSearchEnabled: Boolean = false,
    val ttsAutoRead: Boolean = false,
    val lastCompletedReply: Pair<Long, String>? = null,
    val activeBackend: BackendType = BackendType.REMOTE,
    val activeModelLabel: String = "Select Model",
    val localModels: List<LocalModelEntity> = emptyList(),
    val remoteProviders: List<RemoteProviderEntity> = emptyList(),
    val personas: List<PersonaEntity> = emptyList(),
    val activeLocalModelId: String? = null,
    val activeRemoteProviderId: Long? = null,
    val isLocalModelLoading: Boolean = false,
    val memoryWarning: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(private val container: AppContainer) : ViewModel() {

    private val _activeConversationId = MutableStateFlow<Long?>(null)
    private val _searchQuery = MutableStateFlow("")
    private val _isGenerating = MutableStateFlow(false)
    private val _isSearchingWeb = MutableStateFlow(false)
    private val _streamingContent = MutableStateFlow("")
    private val _liveTps = MutableStateFlow(0f)
    private val _lastCompletedReply = MutableStateFlow<Pair<Long, String>?>(null)
    private var generationJob: Job? = null

    private val messagesFlow = _activeConversationId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else container.messageDao.observeForConversation(id)
    }

    private data class CoreChatData(
        val conversations: List<ConversationEntity>,
        val activeId: Long?,
        val messages: List<MessageEntity>,
        val settings: AppSettings,
        val localModels: List<LocalModelEntity>,
        val remoteProviders: List<RemoteProviderEntity>,
        val personas: List<PersonaEntity>,
        val searchQuery: String
    )

    private data class TelemetryState(
        val isGen: Boolean,
        val isSearching: Boolean,
        val streaming: String,
        val liveTps: Float,
        val lastReply: Pair<Long, String>?
    )

    private val coreDataFlow = combine(
        container.conversationDao.observeAll(),
        _activeConversationId,
        messagesFlow,
        container.settingsRepository.settingsFlow,
        container.localModelDao.observeAll()
    ) { convs, activeId, msgs, settings, locals ->
        CoreChatData(convs, activeId, msgs, settings, locals, emptyList(), emptyList(), "")
    }.combine(container.remoteProviderDao.observeAll()) { core, remotes ->
        core.copy(remoteProviders = remotes)
    }.combine(container.personaDao.observeAll()) { core, personas ->
        core.copy(personas = personas)
    }.combine(_searchQuery) { core, query ->
        core.copy(searchQuery = query)
    }

    private val telemetryFlow = combine(
        _isGenerating,
        _isSearchingWeb,
        _streamingContent,
        _liveTps,
        _lastCompletedReply
    ) { isGen, isSearch, streaming, tps, lastReply ->
        TelemetryState(isGen, isSearch, streaming, tps, lastReply)
    }

    val uiState: StateFlow<ChatUiState> = combine(
        coreDataFlow,
        telemetryFlow,
        container.inferenceManager.localEngine.isModelLoading,
        container.inferenceManager.localEngine.memoryWarning
    ) { core, tele, isLocalLoading, memWarning ->
        val activeLocal = core.localModels.find { it.id == core.settings.activeLocalModelId }
        val activeRemote = core.remoteProviders.find { it.id == core.settings.activeRemoteProviderId }
            ?: core.remoteProviders.firstOrNull()
        val activeConv = core.conversations.find { it.id == core.activeId }

        val label = when (core.settings.activeBackend) {
            BackendType.LOCAL -> activeLocal?.name ?: "No Local Model"
            BackendType.REMOTE -> activeRemote?.let { "${it.name} (${it.modelId})" } ?: "No Provider"
        }

        val filtered = if (core.searchQuery.isBlank()) {
            core.conversations
        } else {
            val q = core.searchQuery.trim().lowercase()
            core.conversations.filter {
                it.title.lowercase().contains(q) || it.modelLabel.lowercase().contains(q)
            }
        }

        // Approximate token count (~4 chars/token) across system prompt + messages + active stream
        val totalChars = (activeConv?.systemPrompt ?: core.settings.generationConfig.systemPrompt).length +
            core.messages.sumOf { it.content.length } +
            tele.streaming.length
        val estimatedTokens = (totalChars / 4).coerceAtLeast(0)

        ChatUiState(
            conversations = core.conversations,
            filteredConversations = filtered,
            searchQuery = core.searchQuery,
            activeConversationId = core.activeId,
            activeConversationTitle = activeConv?.title ?: "N3xLLM",
            activeConversationSystemPrompt = activeConv?.systemPrompt,
            messages = core.messages,
            isGenerating = tele.isGen,
            isSearchingWeb = tele.isSearching,
            streamingContent = tele.streaming,
            liveTokensPerSecond = tele.liveTps,
            estimatedContextTokens = estimatedTokens,
            contextWindowLimit = core.settings.generationConfig.contextLength,
            webSearchEnabled = core.settings.webSearchEnabled,
            ttsAutoRead = core.settings.ttsAutoRead,
            lastCompletedReply = tele.lastReply,
            activeBackend = core.settings.activeBackend,
            activeModelLabel = label,
            localModels = core.localModels,
            remoteProviders = core.remoteProviders,
            personas = core.personas,
            activeLocalModelId = core.settings.activeLocalModelId,
            activeRemoteProviderId = activeRemote?.id,
            isLocalModelLoading = isLocalLoading,
            memoryWarning = memWarning
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ChatUiState()
    )

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun toggleWebSearch() {
        viewModelScope.launch {
            val current = container.settingsRepository.settingsFlow.first().webSearchEnabled
            container.settingsRepository.setWebSearchEnabled(!current)
        }
    }

    fun toggleTtsAutoRead() {
        viewModelScope.launch {
            val current = container.settingsRepository.settingsFlow.first().ttsAutoRead
            container.settingsRepository.setTtsAutoRead(!current)
        }
    }

    fun applyPersona(persona: PersonaEntity) {
        viewModelScope.launch {
            val current = container.settingsRepository.settingsFlow.first().generationConfig
            container.settingsRepository.updateGenerationConfig(
                current.copy(
                    systemPrompt = persona.systemPrompt,
                    temperature = persona.temperature
                )
            )
            _activeConversationId.value?.let { convId ->
                container.conversationDao.getById(convId)?.let { conv ->
                    container.conversationDao.update(conv.copy(systemPrompt = persona.systemPrompt))
                }
            }
        }
    }

    fun savePersona(name: String, description: String, systemPrompt: String, temperature: Float) {
        viewModelScope.launch {
            container.personaDao.upsert(
                PersonaEntity(
                    name = name.trim(),
                    description = description.trim(),
                    systemPrompt = systemPrompt.trim(),
                    temperature = temperature
                )
            )
        }
    }

    fun deletePersona(persona: PersonaEntity) {
        viewModelScope.launch {
            container.personaDao.delete(persona)
        }
    }

    fun newChat() {
        stopGeneration()
        _activeConversationId.value = null
        _streamingContent.value = ""
        _liveTps.value = 0f
    }

    fun selectConversation(id: Long) {
        if (_activeConversationId.value == id) return
        stopGeneration()
        _activeConversationId.value = id
        _streamingContent.value = ""
        _liveTps.value = 0f
    }

    fun deleteConversation(id: Long) {
        viewModelScope.launch {
            if (_activeConversationId.value == id) {
                newChat()
            }
            container.conversationDao.deleteById(id)
        }
    }

    fun updateActiveConversationSystemPrompt(prompt: String?) {
        val convId = _activeConversationId.value ?: return
        viewModelScope.launch {
            container.conversationDao.getById(convId)?.let { conv ->
                val cleaned = prompt?.trim()?.takeIf { it.isNotEmpty() }
                container.conversationDao.update(conv.copy(systemPrompt = cleaned))
            }
        }
    }

    fun selectLocalModel(modelId: String) {
        viewModelScope.launch {
            container.settingsRepository.setActiveLocalModel(modelId)
        }
    }

    fun selectRemoteProvider(providerId: Long) {
        viewModelScope.launch {
            container.settingsRepository.setActiveRemoteProvider(providerId)
        }
    }

    fun sendMessage(
        prompt: String,
        attachmentName: String? = null,
        attachmentContent: String? = null,
        imagePath: String? = null
    ) {
        val trimmed = prompt.trim()
        val hasAttachment = !attachmentName.isNullOrBlank() && !attachmentContent.isNullOrBlank()
        val hasImage = !imagePath.isNullOrBlank()
        if ((trimmed.isEmpty() && !hasAttachment && !hasImage) || _isGenerating.value) return

        val finalPrompt = if (hasAttachment) {
            val chunks = DocumentRagHelper.selectRelevantChunks(
                text = attachmentContent!!,
                query = trimmed.ifBlank { attachmentName!! }
            )
            val joined = chunks.joinToString("\n\n---\n\n")
            buildString {
                if (trimmed.isNotEmpty()) appendLine(trimmed).appendLine()
                appendLine("Attached document: `$attachmentName` (${chunks.size} relevant section${if (chunks.size > 1) "s" else ""})")
                appendLine("```")
                appendLine(joined)
                append("```")
            }
        } else {
            trimmed.ifBlank { "Describe this image." }
        }

        val titleSource = trimmed.ifBlank { attachmentName ?: if (hasImage) "Image Chat" else "New Chat" }

        viewModelScope.launch {
            val state = uiState.value
            val convId = state.activeConversationId ?: createConversation(
                title = titleSource.take(42).let { if (titleSource.length > 42) "$it…" else it },
                backend = state.activeBackend,
                modelLabel = state.activeModelLabel
            ).also { _activeConversationId.value = it }

            container.messageDao.insert(
                MessageEntity(
                    conversationId = convId,
                    role = MessageRole.USER,
                    content = finalPrompt,
                    imagePath = imagePath
                )
            )
            updateConversationTimestamp(convId)
            runInference(convId, searchQueryOverride = trimmed.takeIf { it.isNotBlank() })
        }
    }

    fun editAndResubmitMessage(messageId: Long, newContent: String) {
        val convId = _activeConversationId.value ?: return
        val trimmed = newContent.trim()
        if (trimmed.isEmpty() || _isGenerating.value) return

        viewModelScope.launch {
            container.messageDao.deleteFromMessageId(convId, messageId)
            container.messageDao.insert(
                MessageEntity(
                    conversationId = convId,
                    role = MessageRole.USER,
                    content = trimmed
                )
            )
            updateConversationTimestamp(convId)
            runInference(convId, searchQueryOverride = trimmed)
        }
    }

    fun regenerateLastResponse() {
        val state = uiState.value
        val convId = state.activeConversationId ?: return
        if (_isGenerating.value) return

        viewModelScope.launch {
            val last = state.messages.lastOrNull()
            if (last != null && last.role == MessageRole.ASSISTANT) {
                container.messageDao.deleteById(last.id)
            }
            val lastUser = state.messages.lastOrNull { it.role == MessageRole.USER }?.content
            runInference(convId, searchQueryOverride = lastUser)
        }
    }

    fun exportActiveConversationMarkdown(): String {
        val state = uiState.value
        return buildString {
            appendLine("# ${state.activeConversationTitle}")
            appendLine()
            appendLine("_Model: ${state.activeModelLabel}_")
            state.activeConversationSystemPrompt?.let {
                appendLine()
                appendLine("> System: $it")
            }
            appendLine()
            appendLine("---")
            appendLine()
            state.messages.forEach { msg ->
                val roleLabel = when (msg.role) {
                    MessageRole.USER -> "**You**"
                    MessageRole.ASSISTANT -> "**N3xLLM**"
                    MessageRole.SYSTEM -> "**System**"
                }
                appendLine(roleLabel)
                appendLine()
                appendLine(msg.content)
                appendLine()
            }
        }
    }

    fun stopGeneration() {
        container.inferenceManager.stopAll()
        generationJob?.cancel()
        generationJob = null
        val partial = _streamingContent.value
        val convId = _activeConversationId.value
        if (_isGenerating.value && partial.isNotBlank() && convId != null) {
            viewModelScope.launch {
                container.messageDao.insert(
                    MessageEntity(
                        conversationId = convId,
                        role = MessageRole.ASSISTANT,
                        content = partial
                    )
                )
            }
        }
        _isGenerating.value = false
        _isSearchingWeb.value = false
        _streamingContent.value = ""
        _liveTps.value = 0f
    }

    private suspend fun createConversation(
        title: String,
        backend: BackendType,
        modelLabel: String
    ): Long {
        return container.conversationDao.insert(
            ConversationEntity(
                title = title,
                backendType = backend,
                modelLabel = modelLabel
            )
        )
    }

    private suspend fun updateConversationTimestamp(convId: Long) {
        container.conversationDao.getById(convId)?.let { conv ->
            container.conversationDao.update(conv.copy(updatedAt = System.currentTimeMillis()))
        }
    }

    private fun runInference(convId: Long, searchQueryOverride: String? = null) {
        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            _isGenerating.value = true
            _streamingContent.value = ""
            _liveTps.value = 0f

            val settings = container.settingsRepository.settingsFlow.first()
            val conversation = container.conversationDao.getById(convId)
            val localModel = settings.activeLocalModelId?.let { container.localModelDao.getById(it) }
            val remoteProviders = container.remoteProviderDao.getAll()
            val rawRemote = settings.activeRemoteProviderId?.let { id ->
                remoteProviders.find { it.id == id }
            } ?: remoteProviders.firstOrNull()
            val remoteProvider = rawRemote?.let { container.withDecryptedApiKey(it) }

            var effectiveSystemPrompt = if (!conversation?.systemPrompt.isNullOrBlank()) {
                conversation!!.systemPrompt!!
            } else {
                settings.generationConfig.systemPrompt
            }

            if (settings.webSearchEnabled && !searchQueryOverride.isNullOrBlank()) {
                _isSearchingWeb.value = true
                val searchRes = container.webSearchTool.search(searchQueryOverride)
                _isSearchingWeb.value = false
                searchRes.getOrNull()?.let { results ->
                    val block = container.webSearchTool.formatContextBlock(searchQueryOverride, results)
                    if (block.isNotBlank()) {
                        effectiveSystemPrompt = "$effectiveSystemPrompt\n\n$block"
                    }
                }
            }

            val effectiveConfig = settings.generationConfig.copy(systemPrompt = effectiveSystemPrompt)
            val history = container.messageDao.getForConversation(convId)

            val streamStartNs = System.nanoTime()
            var streamedTokens = 0

            container.inferenceManager.generateStream(
                backendType = settings.activeBackend,
                localModel = localModel,
                remoteProvider = remoteProvider,
                history = history,
                config = effectiveConfig
            ).collect { chunk ->
                when (chunk) {
                    is StreamChunk.Token -> {
                        _streamingContent.value += chunk.text
                        streamedTokens++
                        val elapsed = ((System.nanoTime() - streamStartNs) / 1_000_000_000.0f).coerceAtLeast(0.05f)
                        _liveTps.value = streamedTokens / elapsed
                    }
                    is StreamChunk.Completed -> {
                        val finalContent = chunk.fullText.ifBlank { _streamingContent.value }
                        if (finalContent.isNotBlank()) {
                            val msgId = container.messageDao.insert(
                                MessageEntity(
                                    conversationId = convId,
                                    role = MessageRole.ASSISTANT,
                                    content = finalContent,
                                    tokensPerSecond = chunk.tokensPerSecond,
                                    tokenCount = chunk.tokenCount
                                )
                            )
                            updateConversationTimestamp(convId)
                            _lastCompletedReply.value = msgId to finalContent
                        }
                        _isGenerating.value = false
                        _streamingContent.value = ""
                        _liveTps.value = 0f
                    }
                    is StreamChunk.Error -> {
                        val partial = _streamingContent.value
                        val errorText = if (partial.isNotBlank()) {
                            "$partial\n\n> ⚠️ ${chunk.message}"
                        } else {
                            "⚠️ ${chunk.message}"
                        }
                        container.messageDao.insert(
                            MessageEntity(
                                conversationId = convId,
                                role = MessageRole.ASSISTANT,
                                content = errorText,
                                isError = partial.isBlank()
                            )
                        )
                        _isGenerating.value = false
                        _streamingContent.value = ""
                        _liveTps.value = 0f
                    }
                }
            }
        }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ChatViewModel(container) as T
        }
    }
}
