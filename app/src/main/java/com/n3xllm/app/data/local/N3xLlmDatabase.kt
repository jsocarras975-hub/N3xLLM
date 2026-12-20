package com.n3xllm.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.n3xllm.app.data.model.BackendType
import com.n3xllm.app.data.model.MessageRole
import com.n3xllm.app.data.model.RemoteProviderType

class Converters {
    @TypeConverter
    fun fromBackendType(value: BackendType): String = value.name

    @TypeConverter
    fun toBackendType(value: String): BackendType = BackendType.valueOf(value)

    @TypeConverter
    fun fromMessageRole(value: MessageRole): String = value.name

    @TypeConverter
    fun toMessageRole(value: String): MessageRole = MessageRole.valueOf(value)

    @TypeConverter
    fun fromRemoteProviderType(value: RemoteProviderType): String = value.name

    @TypeConverter
    fun toRemoteProviderType(value: String): RemoteProviderType =
        runCatching { RemoteProviderType.valueOf(value) }.getOrDefault(RemoteProviderType.OPENAI_COMPATIBLE)
}

@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        LocalModelEntity::class,
        RemoteProviderEntity::class,
        PersonaEntity::class
    ],
    version = 2,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class N3xLlmDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun localModelDao(): LocalModelDao
    abstract fun remoteProviderDao(): RemoteProviderDao
    abstract fun personaDao(): PersonaDao

    companion object {
        @Volatile
        private var INSTANCE: N3xLlmDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN imagePath TEXT")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `personas` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `systemPrompt` TEXT NOT NULL,
                        `temperature` REAL NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): N3xLlmDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    N3xLlmDatabase::class.java,
                    "n3xllm.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
