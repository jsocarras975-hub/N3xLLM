package com.n3xllm.app.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.n3xllm.app.data.model.BackendType
import com.n3xllm.app.data.model.MessageRole
import com.n3xllm.app.data.model.RemoteProviderType

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val systemPrompt: String? = null,
    val backendType: BackendType = BackendType.REMOTE,
    val modelLabel: String = ""
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("conversationId")]
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val conversationId: Long,
    val role: MessageRole,
    val content: String,
    val timestamp: Long = System.currentTimeMillis(),
    val tokensPerSecond: Float? = null,
    val tokenCount: Int? = null,
    val isError: Boolean = false,
    val imagePath: String? = null
)

@Entity(tableName = "local_models")
data class LocalModelEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    val fileName: String,
    val filePath: String,
    val sizeBytes: Long,
    val quantization: String,
    val parameterSize: String,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "remote_providers")
data class RemoteProviderEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val providerType: RemoteProviderType,
    val baseUrl: String,
    val apiKey: String,
    val modelId: String,
    val isDefault: Boolean = false
)

@Entity(tableName = "personas")
data class PersonaEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val description: String,
    val systemPrompt: String,
    val temperature: Float = 0.7f
)
