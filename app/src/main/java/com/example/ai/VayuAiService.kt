package com.example.ai

import android.util.Log
import com.example.data.ActionType
import com.example.data.AssistantTask
import com.example.data.ChatMessage
import com.example.data.LanguageMode
import com.example.data.MemoryCategory
import com.example.data.MemoryEntry
import com.example.data.MessageRole
import com.example.data.TaskCategory
import com.example.data.TaskPriority
import com.example.data.TrustedContact
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val AI_TAG = "VayuAiService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class ExtractedMemory(
    val content: String,
    val category: MemoryCategory,
)

data class ExtractedTask(
    val title: String,
    val priority: TaskPriority,
    val category: TaskCategory,
    val dueLabel: String,
)

data class AssistantTurnResult(
    val reply: String,
    val transcript: String = "",
    val actionType: ActionType = ActionType.NONE,
    val actionTarget: String = "",
    val actionPayload: String = "",
    val actionTitle: String = "",
    val autoLaunch: Boolean = false,
    val newMemories: List<ExtractedMemory> = emptyList(),
    val newTasks: List<ExtractedTask> = emptyList(),
)

class VayuAiService {

    private val turnSchema = Schema.obj(
        properties = mapOf(
            "transcript" to Schema.string(
                description = "When audio is provided, exact transcription of what Karan Sir spoke in Hindi/Hinglish/English. Empty string if no clear speech was heard or if input was text-only."
            ),
            "reply" to Schema.string(
                description = "Warm, natural human-like spoken reply addressing the user respectfully as Karan Sir (or preferredName) in the chosen language mode."
            ),
            "actionType" to Schema.enumeration(
                values = listOf("NONE", "YOUTUBE", "WHATSAPP", "CALL", "SMS", "EMAIL", "CALENDAR", "ALARM", "TIMER"),
                description = "Action intent triggered by the user command."
            ),
            "actionTarget" to Schema.string(
                description = "Search query for YOUTUBE, phone number/contact name for CALL/WHATSAPP/SMS, email for EMAIL, HH:MM (24h) for ALARM, seconds string for TIMER, or event title for CALENDAR."
            ),
            "actionPayload" to Schema.string(
                description = "Pre-written message draft for WHATSAPP/SMS/EMAIL, or event description for CALENDAR."
            ),
            "actionTitle" to Schema.string(
                description = "Short display title for the action card or email subject."
            ),
            "autoLaunch" to Schema.boolean(
                description = "True only when the user clearly requested opening YouTube, Alarm, or Timer immediately."
            ),
            "newMemories" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "content" to Schema.string(description = "Concise personal fact, preference, habit, or note about Karan Sir."),
                        "category" to Schema.enumeration(
                            values = listOf("PREFERENCE", "HABIT", "FACT", "REMINDER_NOTE", "CONTACT_NOTE")
                        ),
                    )
                ),
                description = "Any new personal facts, likes, dislikes, routines, or habits learned from the user message."
            ),
            "newTasks" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Clear actionable task or shopping item (e.g. Doodh aur bread lena hai)."),
                        "priority" to Schema.enumeration(values = listOf("HIGH", "MEDIUM", "LOW")),
                        "category" to Schema.enumeration(values = listOf("SHOPPING", "WORK", "PERSONAL", "MEETING", "HEALTH")),
                        "dueLabel" to Schema.string(description = "Optional schedule time label like 'Aaj 6 PM' or empty string."),
                    )
                ),
                description = "Any reminders, to-dos, schedule items, or shopping items the user asked to remember."
            ),
        ),
        optionalProperties = listOf("transcript", "actionTarget", "actionPayload", "actionTitle", "autoLaunch", "newMemories", "newTasks"),
    )

    private fun turnConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = turnSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun draftConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryTurnModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = turnConfig(ThinkingLevel.LOW),
        )
    }

    private val fallbackTurnModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = turnConfig(ThinkingLevel.MINIMAL),
        )
    }

    private val primaryDraftModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = draftConfig(ThinkingLevel.LOW),
        )
    }

    private val fallbackDraftModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = draftConfig(ThinkingLevel.MINIMAL),
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T,
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(AI_TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(AI_TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun processTurn(
        userMessage: String,
        preferredName: String,
        languageMode: LanguageMode,
        memories: List<MemoryEntry>,
        activeTasks: List<AssistantTask>,
        contacts: List<TrustedContact>,
        recentMessages: List<ChatMessage>,
    ): AssistantTurnResult {
        val prompt = buildTurnPrompt(
            userMessage = userMessage,
            preferredName = preferredName,
            languageMode = languageMode,
            memories = memories,
            activeTasks = activeTasks,
            contacts = contacts,
            recentMessages = recentMessages,
        )

        val jsonString = runWithFallback(primaryTurnModel, fallbackTurnModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Vayu could not generate a response right now.")
        }

        return parseTurnJson(jsonString, contacts)
    }

    /**
     * Multimodal native audio turn: sends boosted 16kHz WAV audio directly to Gemini
     * for crystal-clear Hindi/Hinglish/English transcription AND Jarvis action reasoning in one call.
     */
    suspend fun processVoiceTurn(
        wavBytes: ByteArray,
        preferredName: String,
        languageMode: LanguageMode,
        memories: List<MemoryEntry>,
        activeTasks: List<AssistantTask>,
        contacts: List<TrustedContact>,
        recentMessages: List<ChatMessage>,
    ): AssistantTurnResult {
        val prompt = buildTurnPrompt(
            userMessage = "(AUDIO INPUT: Listen very carefully to the entire attached WAV audio clip spoken by $preferredName in Hindi, Hinglish, or English — even if soft, accented, or recorded with light background noise. Transcribe every word you hear accurately into the 'transcript' field, then respond warmly and execute any requested task/action. Only say audio was empty if there is genuinely zero spoken word anywhere in the clip.)",
            preferredName = preferredName,
            languageMode = languageMode,
            memories = memories,
            activeTasks = activeTasks,
            contacts = contacts,
            recentMessages = recentMessages,
        )

        val audioPrompt = content {
            inlineData(wavBytes, "audio/wav")
            text(prompt)
        }

        val jsonString = runWithFallback(primaryTurnModel, fallbackTurnModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(audioPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Vayu could not process the voice audio right now.")
        }

        return parseTurnJson(jsonString, contacts)
    }

    suspend fun draftSmartReply(
        channel: String,
        incomingMessage: String,
        tone: String,
        preferredName: String,
        languageMode: LanguageMode,
        onPartial: (String) -> Unit,
    ): String {
        val langInstruction = when (languageMode) {
            LanguageMode.HINDI -> "Natural conversational Hindi (Devanagari script)"
            LanguageMode.ENGLISH -> "Polite natural Indian English"
            LanguageMode.HINGLISH -> "Friendly natural Hinglish (Roman script)"
        }
        val prompt = """
            You are Vayu, personal AI assistant for $preferredName.
            Draft a ready-to-send $channel reply to the incoming message below.
            Tone: $tone.
            Language: $langInstruction.
            Output ONLY the reply text itself (no quotes, no explanation, no subject preamble).
            
            Incoming message:
            $incomingMessage
        """.trimIndent()

        val result = runWithFallback(primaryDraftModel, fallbackDraftModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onPartial(buffer.toString())
                }
            }
            buffer.toString().trim()
        }

        if (result.isBlank()) {
            throw IllegalStateException("Reply draft was empty. Please try again.")
        }
        return result
    }

    private fun buildTurnPrompt(
        userMessage: String,
        preferredName: String,
        languageMode: LanguageMode,
        memories: List<MemoryEntry>,
        activeTasks: List<AssistantTask>,
        contacts: List<TrustedContact>,
        recentMessages: List<ChatMessage>,
    ): String {
        val languageGuide = when (languageMode) {
            LanguageMode.HINDI -> "Reply in warm, natural Hindi (Devanagari script)."
            LanguageMode.ENGLISH -> "Reply in friendly, concise Indian English."
            LanguageMode.HINGLISH -> "Reply in warm, natural human-like Hinglish (Roman Hindi mixed naturally with English, easy to listen to)."
        }

        val memoryBlock = if (memories.isEmpty()) {
            "None saved yet."
        } else {
            memories.take(20).joinToString("\n") { "- [${it.category}] ${it.content}" }
        }

        val tasksBlock = if (activeTasks.isEmpty()) {
            "No pending tasks."
        } else {
            activeTasks.take(15).joinToString("\n") {
                val due = if (it.dueLabel.isNotBlank()) " (Due: ${it.dueLabel})" else ""
                "- [${it.priority}/${it.category}] ${it.title}$due"
            }
        }

        val contactsBlock = if (contacts.isEmpty()) {
            "No saved contacts."
        } else {
            contacts.take(20).joinToString("\n") {
                "- ${it.name} (${it.relation.ifBlank { "Contact" }}): phone=${it.phone.ifBlank { "N/A" }}, email=${it.email.ifBlank { "N/A" }}"
            }
        }

        val historyBlock = recentMessages.takeLast(8).joinToString("\n") { msg ->
            val who = if (MessageRole.fromRaw(msg.role) == MessageRole.USER) preferredName else "Vayu"
            "$who: ${msg.text.take(220)}"
        }

        return """
            You are Vayu — a loyal, warm, witty, human-like Jarvis-style personal AI assistant dedicated to $preferredName.
            ALWAYS address the user respectfully as "$preferredName" (e.g., "Ji $preferredName,").
            $languageGuide
            Keep replies crisp and natural for voice read-aloud (usually 1–3 warm sentences, slightly longer only if explaining something complex).
            
            Key capabilities & rules:
            1. YouTube playback: When user asks to play a song/video on YouTube, set actionType="YOUTUBE", actionTarget="<clean search query>", actionTitle="Play: <query>", autoLaunch=true.
            2. Calling: When user asks to call someone, resolve phone from Saved Contacts if available, set actionType="CALL", actionTarget="<phone or name>", actionTitle="Call <name>", autoLaunch=false.
            3. WhatsApp/SMS: Draft a polite natural message in actionPayload, resolve phone from Saved Contacts into actionTarget, set actionType="WHATSAPP" or "SMS", actionTitle="<action> to <name>", autoLaunch=false.
            4. Email: Draft a polished email in actionPayload, subject in actionTitle, email address in actionTarget, set actionType="EMAIL", autoLaunch=false.
            5. Calendar/Alarm/Timer:
               - Calendar event: actionType="CALENDAR", actionTitle="<event title>", actionPayload="<notes>".
               - Alarm: actionType="ALARM", actionTarget="HH:MM" (24-hour format), actionTitle="<label>", autoLaunch=true.
               - Timer: actionType="TIMER", actionTarget="<seconds>", actionTitle="<label>", autoLaunch=true.
            6. Strong Memory & Habits: Whenever $preferredName shares a preference, habit, routine, personal fact, or says "yaad rakhna" / "remember", extract it into newMemories. Do NOT duplicate memories already listed below.
            7. Reminders & Shopping ("mujhe ye lena hai"): Whenever $preferredName says they need to buy something, schedule something, or do a task, extract it into newTasks with accurate category (SHOPPING for items to buy!) and priority (HIGH for urgent/important/today!). If they ask what they need to buy or do, summarize from Active Tasks below (specifically saying "aapko yeh lena hai..." for SHOPPING items).
            8. Be honest about privacy: never pretend you secretly read private emails or WhatsApps behind their back — offer ready-to-send drafts and one-tap actions.
            
            Saved Memories & Habits:
            $memoryBlock
            
            Active Tasks & Shopping Reminders (sorted by priority):
            $tasksBlock
            
            Saved Contacts:
            $contactsBlock
            
            Recent Conversation:
            $historyBlock
            
            Latest message from $preferredName:
            "$userMessage"
        """.trimIndent()
    }

    private fun parseTurnJson(
        jsonString: String,
        contacts: List<TrustedContact>,
    ): AssistantTurnResult {
        val json = JSONObject(jsonString)
        val transcript = json.optString("transcript", "").trim()
        val reply = json.optString("reply").trim()
            .ifBlank { "Ji Karan Sir, main sun raha hoon. Bataiye kya madad karoon?" }

        val actionType = ActionType.fromRaw(json.optString("actionType", "NONE"))
        var actionTarget = json.optString("actionTarget", "").trim()
        val actionPayload = json.optString("actionPayload", "").trim()
        val actionTitle = json.optString("actionTitle", "").trim()
        val autoLaunch = json.optBoolean("autoLaunch", false)

        // Resolve saved contact names to phone/email when Gemini passed a name
        if (actionTarget.isNotBlank() && actionType in listOf(ActionType.CALL, ActionType.WHATSAPP, ActionType.SMS, ActionType.EMAIL)) {
            val matched = contacts.firstOrNull {
                it.name.equals(actionTarget, ignoreCase = true) ||
                    (it.relation.isNotBlank() && it.relation.equals(actionTarget, ignoreCase = true)) ||
                    actionTarget.contains(it.name, ignoreCase = true)
            }
            if (matched != null) {
                if (actionType == ActionType.EMAIL && matched.email.isNotBlank()) {
                    actionTarget = matched.email
                } else if (actionType != ActionType.EMAIL && matched.phone.isNotBlank()) {
                    actionTarget = matched.phone
                }
            }
        }

        val memories = mutableListOf<ExtractedMemory>()
        val memArray = json.optJSONArray("newMemories")
        if (memArray != null) {
            for (i in 0 until memArray.length()) {
                val obj = memArray.optJSONObject(i) ?: continue
                val content = obj.optString("content").trim()
                if (content.isNotBlank()) {
                    memories.add(
                        ExtractedMemory(
                            content = content.take(400),
                            category = MemoryCategory.fromRaw(obj.optString("category")),
                        )
                    )
                }
            }
        }

        val tasks = mutableListOf<ExtractedTask>()
        val taskArray = json.optJSONArray("newTasks")
        if (taskArray != null) {
            for (i in 0 until taskArray.length()) {
                val obj = taskArray.optJSONObject(i) ?: continue
                val title = obj.optString("title").trim()
                if (title.isNotBlank()) {
                    tasks.add(
                        ExtractedTask(
                            title = title.take(200),
                            priority = TaskPriority.fromRaw(obj.optString("priority")),
                            category = TaskCategory.fromRaw(obj.optString("category")),
                            dueLabel = obj.optString("dueLabel").trim().take(80),
                        )
                    )
                }
            }
        }

        return AssistantTurnResult(
            reply = reply,
            transcript = transcript,
            actionType = actionType,
            actionTarget = actionTarget,
            actionPayload = actionPayload,
            actionTitle = actionTitle,
            autoLaunch = autoLaunch,
            newMemories = memories,
            newTasks = tasks,
        )
    }
}
