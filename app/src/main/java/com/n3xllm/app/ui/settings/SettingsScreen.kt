package com.n3xllm.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.n3xllm.app.data.model.GenerationConfig
import com.n3xllm.app.data.preferences.AppSettings
import com.n3xllm.app.data.preferences.SettingsRepository
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settingsRepository: SettingsRepository,
    onBack: () -> Unit
) {
    val appSettings by settingsRepository.settingsFlow.collectAsState(initial = AppSettings())
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var systemPrompt by remember { mutableStateOf(appSettings.generationConfig.systemPrompt) }
    var temperature by remember { mutableFloatStateOf(appSettings.generationConfig.temperature) }
    var topP by remember { mutableFloatStateOf(appSettings.generationConfig.topP) }
    var maxTokens by remember { mutableIntStateOf(appSettings.generationConfig.maxTokens) }
    var contextLength by remember { mutableIntStateOf(appSettings.generationConfig.contextLength) }
    var threads by remember { mutableIntStateOf(appSettings.generationConfig.threads) }
    var gpuLayers by remember { mutableIntStateOf(appSettings.generationConfig.gpuLayers) }

    LaunchedEffect(appSettings) {
        systemPrompt = appSettings.generationConfig.systemPrompt
        temperature = appSettings.generationConfig.temperature
        topP = appSettings.generationConfig.topP
        maxTokens = appSettings.generationConfig.maxTokens
        contextLength = appSettings.generationConfig.contextLength
        threads = appSettings.generationConfig.threads
        gpuLayers = appSettings.generationConfig.gpuLayers
    }

    val presets = listOf(
        "Default" to GenerationConfig.DEFAULT_SYSTEM_PROMPT,
        "Coder" to "You are an expert software engineer. Provide clean, idiomatic code with brief explanations.",
        "Concise" to "Answer as concisely as possible using bullet points when helpful.",
        "Creative" to "You are a creative writer and brainstorming partner. Think vividly and explore novel angles."
    )

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Inference Settings") }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "System Prompt",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                presets.forEach { (label, prompt) ->
                    AssistChip(
                        onClick = { systemPrompt = prompt },
                        label = { Text(label) }
                    )
                }
            }

            OutlinedTextField(
                value = systemPrompt,
                onValueChange = { systemPrompt = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                maxLines = 6,
                label = { Text("System Instructions") }
            )

            Text(
                text = "Sampling Parameters",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )

            LabeledSlider(
                label = "Temperature",
                valueText = "%.2f".format(temperature),
                value = temperature,
                range = 0.0f..2.0f,
                onValueChange = { temperature = it }
            )

            LabeledSlider(
                label = "Top-P",
                valueText = "%.2f".format(topP),
                value = topP,
                range = 0.1f..1.0f,
                onValueChange = { topP = it }
            )

            LabeledSlider(
                label = "Max Output Tokens",
                valueText = maxTokens.toString(),
                value = maxTokens.toFloat(),
                range = 128f..4096f,
                onValueChange = { maxTokens = (it / 64f).roundToInt() * 64 }
            )

            Text(
                text = "On-Device (llama.cpp) Hardware",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )

            LabeledSlider(
                label = "Context Window (n_ctx)",
                valueText = contextLength.toString(),
                value = contextLength.toFloat(),
                range = 512f..8192f,
                onValueChange = { contextLength = (it / 512f).roundToInt() * 512 }
            )

            LabeledSlider(
                label = "CPU Threads",
                valueText = threads.toString(),
                value = threads.toFloat(),
                range = 1f..8f,
                onValueChange = { threads = it.roundToInt() }
            )

            LabeledSlider(
                label = "GPU Offload Layers (Vulkan)",
                valueText = if (gpuLayers == 0) "0 (CPU only)" else gpuLayers.toString(),
                value = gpuLayers.toFloat(),
                range = 0f..99f,
                onValueChange = { gpuLayers = it.roundToInt() }
            )

            Spacer(Modifier.height(8.dp))

            Button(
                onClick = {
                    scope.launch {
                        settingsRepository.updateGenerationConfig(
                            GenerationConfig(
                                temperature = temperature,
                                topP = topP,
                                maxTokens = maxTokens,
                                contextLength = contextLength,
                                threads = threads,
                                gpuLayers = gpuLayers,
                                systemPrompt = systemPrompt
                            )
                        )
                        snackbarHostState.showSnackbar("Settings saved")
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save Settings")
            }

            OutlinedButton(
                onClick = {
                    val defaults = GenerationConfig()
                    systemPrompt = defaults.systemPrompt
                    temperature = defaults.temperature
                    topP = defaults.topP
                    maxTokens = defaults.maxTokens
                    contextLength = defaults.contextLength
                    threads = defaults.threads
                    gpuLayers = defaults.gpuLayers
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Reset to Defaults")
            }
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column {
        Text(
            text = "$label: $valueText",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range
        )
    }
}
