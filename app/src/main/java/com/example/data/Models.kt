package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class LanguageMode(val label: String, val speechLocale: String) {
    HINGLISH("Hinglish", "hi-IN"),
    HINDI("हिंदी", "hi-IN"),
    ENGLISH("English", "en-IN");

    companion object {
        fun fromRaw(raw: String?): LanguageMode =
            entries.firstOrNull { it.name == raw } ?: HINGLISH
    }
}

enum class TaskPriority(val label: String, val sortWeight: Int) {
    HIGH("Urgent", 0),
    MEDIUM("Normal", 1),
    LOW("Later", 2);

    companion object {
        fun fromRaw(raw: String?): TaskPriority =
            entries.firstOrNull { it.name == raw } ?: MEDIUM
    }
}

enum class TaskCategory(val label: String) {
    SHOPPING("Shopping"),
    WORK("Work"),
    PERSONAL("Personal"),
    MEETING("Meeting"),
    HEALTH("Health");

    companion object {
        fun fromRaw(raw: String?): TaskCategory =
            entries.firstOrNull { it.name == raw } ?: PERSONAL
    }
}

enum class MemoryCategory(val label: String) {
    PREFERENCE("Preference"),
    HABIT("Habit"),
    FACT("Fact"),
    REMINDER_NOTE("Note"),
    CONTACT_NOTE("Contact");

    companion object {
        fun fromRaw(raw: String?): MemoryCategory =
            entries.firstOrNull { it.name == raw } ?: FACT
    }
}

enum class MemorySource {
    VOICE,
    CHAT,
    MANUAL;

    companion object {
        fun fromRaw(raw: String?): MemorySource =
            entries.firstOrNull { it.name == raw } ?: CHAT
    }
}

enum class MessageRole {
    USER,
    ASSISTANT;

    companion object {
        fun fromRaw(raw: String?): MessageRole =
            entries.firstOrNull { it.name == raw } ?: ASSISTANT
    }
}

enum class ActionType(val label: String) {
    NONE(""),
    YOUTUBE("Open YouTube"),
    WHATSAPP("Open WhatsApp"),
    CALL("Call"),
    SMS("Send SMS"),
    EMAIL("Draft Email"),
    CALENDAR("Add Calendar"),
    ALARM("Set Alarm"),
    TIMER("Start Timer");

    companion object {
        fun fromRaw(raw: String?): ActionType =
            entries.firstOrNull { it.name == raw?.uppercase() } ?: NONE
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val preferredName: String = "Karan Sir",
    val languageMode: String = LanguageMode.HINGLISH.name,
    val autoSpeak: Boolean = true,
    val voiceEnabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class AssistantTask(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val notes: String = "",
    val priority: String = TaskPriority.MEDIUM.name,
    val category: String = TaskCategory.PERSONAL.name,
    val dueLabel: String = "",
    val completed: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class MemoryEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val content: String = "",
    val category: String = MemoryCategory.FACT.name,
    val source: String = MemorySource.CHAT.name,
    val pinned: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = MessageRole.ASSISTANT.name,
    val text: String = "",
    val actionType: String = ActionType.NONE.name,
    val actionTarget: String = "",
    val actionPayload: String = "",
    val actionTitle: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class TrustedContact(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val relation: String = "",
    val phone: String = "",
    val email: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)
