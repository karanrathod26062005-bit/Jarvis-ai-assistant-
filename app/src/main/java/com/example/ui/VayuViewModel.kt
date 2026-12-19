package com.example.ui

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.VayuAiService
import com.example.core.ActionDispatcher
import com.example.core.CancelledRecordingException
import com.example.core.DirectVoiceRecorder
import com.example.core.JarvisVoiceStyle
import com.example.core.VoiceEngine
import com.example.core.VoiceLockEngine
import com.example.core.VoiceLockState
import com.example.core.VoiceLockStrictness
import com.example.core.VoiceSettings
import com.example.data.ActionType
import com.example.data.AssistantTask
import com.example.data.ChatMessage
import com.example.data.LanguageMode
import com.example.data.MemoryCategory
import com.example.data.MemoryEntry
import com.example.data.MemorySource
import com.example.data.MessageRole
import com.example.data.TaskCategory
import com.example.data.TaskPriority
import com.example.data.TrustedContact
import com.example.data.UserProfile
import com.example.data.VayuRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val VM_TAG = "VayuViewModel"
private const val STOP_TIMEOUT_MS = 5000L

sealed interface DataUiState<out T> {
    data object Loading : DataUiState<Nothing>
    data class Success<T>(val data: T) : DataUiState<T>
    data class Error(val message: String) : DataUiState<Nothing>
}

sealed interface AssistantStatus {
    data object Idle : AssistantStatus
    data object Thinking : AssistantStatus
    data class Error(val message: String) : AssistantStatus
}

data class DraftUiState(
    val channel: String = "WhatsApp",
    val tone: String = "Polite",
    val incoming: String = "",
    val draft: String = "",
    val generating: Boolean = false,
    val error: String? = null,
)

class VayuViewModel(
    private val repository: VayuRepository,
    private val aiService: VayuAiService,
    private val voiceEngine: VoiceEngine,
    private val voiceLockEngine: VoiceLockEngine,
    private val appContext: Context,
    private val currentUserId: String,
) : ViewModel() {

    private val directRecorder = DirectVoiceRecorder()
    private val _directVoiceError = MutableStateFlow<String?>(null)

    val listening: StateFlow<Boolean> = combine(
        directRecorder.recording,
        voiceEngine.listening,
    ) { direct, legacy -> direct || legacy }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    val speaking: StateFlow<Boolean> = voiceEngine.speaking

    val rmsLevel: StateFlow<Float> = combine(
        directRecorder.recording,
        directRecorder.level,
        voiceEngine.rmsLevel,
    ) { directActive, directLvl, legacyLvl -> if (directActive) directLvl else legacyLvl }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), 0f)

    val recordingElapsedSec: StateFlow<Float> = directRecorder.elapsedSec
    val speechDetected: StateFlow<Boolean> = directRecorder.speechDetected
    val lastMicInfo: StateFlow<String> = directRecorder.lastCaptureInfo
    val micBoost: StateFlow<Float> = directRecorder.manualBoost

    val partialText: StateFlow<String> = voiceEngine.partialText

    val voiceError: StateFlow<String?> = combine(
        _directVoiceError,
        voiceEngine.voiceError,
    ) { directErr, engineErr -> directErr ?: engineErr }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    val voiceSettings: StateFlow<VoiceSettings> = voiceEngine.settings
    val ttsReady: StateFlow<Boolean> = voiceEngine.ttsReady
    val ttsStatus: StateFlow<String> = voiceEngine.ttsStatus
    val systemSpeechFallbackEvent: StateFlow<Int> = voiceEngine.systemSpeechFallbackEvent
    val voiceLockState: StateFlow<VoiceLockState> = voiceLockEngine.state
    val voiceCaptureLevel: StateFlow<Float> = voiceLockEngine.captureLevel

    private val _assistantStatus = MutableStateFlow<AssistantStatus>(AssistantStatus.Idle)
    val assistantStatus: StateFlow<AssistantStatus> = _assistantStatus.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    private val _draftState = MutableStateFlow(DraftUiState())
    val draftState: StateFlow<DraftUiState> = _draftState.asStateFlow()

    val profileState: StateFlow<DataUiState<UserProfile?>> = repository.observeProfile(currentUserId)
        .map<UserProfile?, DataUiState<UserProfile?>> { DataUiState.Success(it) }
        .catch { error -> emitStreamError(error, "profile") }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DataUiState.Loading)

    val tasksState: StateFlow<DataUiState<List<AssistantTask>>> = repository.observeTasks(currentUserId)
        .map<List<AssistantTask>, DataUiState<List<AssistantTask>>> { DataUiState.Success(it) }
        .catch { error -> emitStreamError(error, "tasks") }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DataUiState.Loading)

    val memoriesState: StateFlow<DataUiState<List<MemoryEntry>>> = repository.observeMemories(currentUserId)
        .map<List<MemoryEntry>, DataUiState<List<MemoryEntry>>> { DataUiState.Success(it) }
        .catch { error -> emitStreamError(error, "memories") }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DataUiState.Loading)

    val messagesState: StateFlow<DataUiState<List<ChatMessage>>> = repository.observeMessages(currentUserId)
        .map<List<ChatMessage>, DataUiState<List<ChatMessage>>> { DataUiState.Success(it) }
        .catch { error -> emitStreamError(error, "messages") }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DataUiState.Loading)

    val contactsState: StateFlow<DataUiState<List<TrustedContact>>> = repository.observeContacts(currentUserId)
        .map<List<TrustedContact>, DataUiState<List<TrustedContact>>> { DataUiState.Success(it) }
        .catch { error -> emitStreamError(error, "contacts") }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DataUiState.Loading)

    init {
        viewModelScope.launch {
            repository.ensureDefaultProfile(currentUserId)
        }
    }

    private suspend fun <T> kotlinx.coroutines.flow.FlowCollector<DataUiState<T>>.emitStreamError(
        error: Throwable,
        label: String,
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(VM_TAG, "Error observing $label", rootError)
        emit(DataUiState.Error(rootError.message ?: "Failed to load $label"))
    }

    private fun currentProfile(): UserProfile {
        return (profileState.value as? DataUiState.Success)?.data ?: UserProfile(userId = currentUserId)
    }

    private fun currentTasks(): List<AssistantTask> {
        return (tasksState.value as? DataUiState.Success)?.data.orEmpty()
    }

    private fun currentMemories(): List<MemoryEntry> {
        return (memoriesState.value as? DataUiState.Success)?.data.orEmpty()
    }

    private fun currentMessages(): List<ChatMessage> {
        return (messagesState.value as? DataUiState.Success)?.data.orEmpty()
    }

    private fun currentContacts(): List<TrustedContact> {
        return (contactsState.value as? DataUiState.Success)?.data.orEmpty()
    }

    fun sendCommand(rawText: String, fromVoice: Boolean = false) {
        val text = rawText.trim()
        if (text.isBlank()) return
        if (_assistantStatus.value is AssistantStatus.Thinking) return

        voiceEngine.stopSpeaking()
        voiceEngine.clearError()

        viewModelScope.launch {
            _assistantStatus.value = AssistantStatus.Thinking
            val profile = currentProfile()
            val langMode = LanguageMode.fromRaw(profile.languageMode)
            val memories = currentMemories()
            val activeTasks = currentTasks().filter { !it.completed }
            val contacts = currentContacts()
            val history = currentMessages()

            val saveUser = repository.addMessage(currentUserId, MessageRole.USER, text)
            if (saveUser.isFailure) {
                _bannerMessage.value = "Message save nahi ho saka: ${saveUser.exceptionOrNull()?.localizedMessage ?: "Error"}"
            }

            try {
                val result = aiService.processTurn(
                    userMessage = text,
                    preferredName = profile.preferredName.ifBlank { "Karan Sir" },
                    languageMode = langMode,
                    memories = memories,
                    activeTasks = activeTasks,
                    contacts = contacts,
                    recentMessages = history,
                )

                // Save extracted long-term memories & habits
                var memSavedCount = 0
                result.newMemories.forEach { mem ->
                    val alreadyExists = memories.any { it.content.equals(mem.content, ignoreCase = true) }
                    if (!alreadyExists) {
                        val res = repository.addMemory(
                            userId = currentUserId,
                            content = mem.content,
                            category = mem.category,
                            source = if (fromVoice) MemorySource.VOICE else MemorySource.CHAT,
                            pinned = false,
                        )
                        if (res.isSuccess) memSavedCount++
                    }
                }

                // Save extracted reminders / shopping items / tasks
                var taskSavedCount = 0
                result.newTasks.forEach { task ->
                    val res = repository.addTask(
                        userId = currentUserId,
                        title = task.title,
                        priority = task.priority,
                        category = task.category,
                        dueLabel = task.dueLabel,
                    )
                    if (res.isSuccess) taskSavedCount++
                }

                repository.addMessage(
                    userId = currentUserId,
                    role = MessageRole.ASSISTANT,
                    text = result.reply,
                    actionType = result.actionType,
                    actionTarget = result.actionTarget,
                    actionPayload = result.actionPayload,
                    actionTitle = result.actionTitle,
                )

                _assistantStatus.value = AssistantStatus.Idle

                val noteParts = buildList {
                    if (memSavedCount > 0) add("$memSavedCount memory saved")
                    if (taskSavedCount > 0) add("$taskSavedCount task added")
                }
                if (noteParts.isNotEmpty()) {
                    _bannerMessage.value = noteParts.joinToString(" • ") + ", ${profile.preferredName}"
                }

                if (profile.autoSpeak) {
                    voiceEngine.speak(result.reply, langMode.speechLocale)
                }

                if (result.autoLaunch && result.actionType != ActionType.NONE) {
                    dispatchAction(result.actionType, result.actionTarget, result.actionPayload, result.actionTitle)
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(VM_TAG, "AI request timed out", e)
                _assistantStatus.value = AssistantStatus.Error("Response time out ho gaya, Karan Sir. Dobara try karein.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(VM_TAG, "AI turn failed", e)
                _assistantStatus.value = AssistantStatus.Error(
                    e.localizedMessage ?: "Vayu se connect nahi ho saka. Please try again."
                )
            }
        }
    }

    fun startVoiceListening() {
        val lock = voiceLockEngine.state.value
        if (lock.verifying || lock.enrolling) return
        if (directRecorder.recording.value) {
            directRecorder.requestStop()
            return
        }
        if (_assistantStatus.value is AssistantStatus.Thinking) return

        voiceEngine.stopSpeaking()
        voiceEngine.clearError()
        _directVoiceError.value = null

        viewModelScope.launch {
            val profile = currentProfile()
            val langMode = LanguageMode.fromRaw(profile.languageMode)
            val preferredName = profile.preferredName.ifBlank { "Karan Sir" }

            val clipResult = directRecorder.recordClip()
            if (clipResult.isFailure) {
                val ex = clipResult.exceptionOrNull()
                if (ex is CancelledRecordingException) {
                    return@launch
                }
                val errMsg = ex?.localizedMessage
                    ?: "Mic audio capture nahi ho saka."
                Log.w(VM_TAG, "Direct mic capture failed: $errMsg")
                _directVoiceError.value = "$errMsg — System Mic Dialog try kar sakte hain."
                return@launch
            }

            val clip = clipResult.getOrThrow()

            // Single-tap on-device Voice Lock verification on the exact same boosted audio clip
            val currentLock = voiceLockEngine.state.value
            if (currentLock.enabled && currentLock.enrolled && !currentLock.isSessionActive()) {
                val verifyResult = voiceLockEngine.verifyFromPcm(clip.pcm)
                if (!verifyResult.matched) {
                    _bannerMessage.value = verifyResult.reason
                    voiceEngine.speak(
                        "Maaf kijiye, main sirf $preferredName ki aawaz hi sunta hoon.",
                        langMode.speechLocale,
                    )
                    return@launch
                } else {
                    _bannerMessage.value = verifyResult.reason
                }
            }

            // Send crystal-clear boosted WAV audio directly to Gemini for Hindi/Hinglish understanding
            _assistantStatus.value = AssistantStatus.Thinking
            val memories = currentMemories()
            val activeTasks = currentTasks().filter { !it.completed }
            val contacts = currentContacts()
            val history = currentMessages()

            try {
                val result = aiService.processVoiceTurn(
                    wavBytes = clip.wavBytes,
                    preferredName = preferredName,
                    languageMode = langMode,
                    memories = memories,
                    activeTasks = activeTasks,
                    contacts = contacts,
                    recentMessages = history,
                )

                val spokenText = result.transcript.trim()
                if (spokenText.isNotBlank()) {
                    repository.addMessage(currentUserId, MessageRole.USER, spokenText)
                }

                // Persist extracted memories & tasks
                var memSavedCount = 0
                result.newMemories.forEach { mem ->
                    val alreadyExists = memories.any { it.content.equals(mem.content, ignoreCase = true) }
                    if (!alreadyExists) {
                        val res = repository.addMemory(
                            userId = currentUserId,
                            content = mem.content,
                            category = mem.category,
                            source = MemorySource.VOICE,
                            pinned = false,
                        )
                        if (res.isSuccess) memSavedCount++
                    }
                }

                var taskSavedCount = 0
                result.newTasks.forEach { task ->
                    val res = repository.addTask(
                        userId = currentUserId,
                        title = task.title,
                        priority = task.priority,
                        category = task.category,
                        dueLabel = task.dueLabel,
                    )
                    if (res.isSuccess) taskSavedCount++
                }

                repository.addMessage(
                    userId = currentUserId,
                    role = MessageRole.ASSISTANT,
                    text = result.reply,
                    actionType = result.actionType,
                    actionTarget = result.actionTarget,
                    actionPayload = result.actionPayload,
                    actionTitle = result.actionTitle,
                )

                _assistantStatus.value = AssistantStatus.Idle

                val noteParts = buildList {
                    if (memSavedCount > 0) add("$memSavedCount memory saved")
                    if (taskSavedCount > 0) add("$taskSavedCount task added")
                }
                if (noteParts.isNotEmpty()) {
                    _bannerMessage.value = noteParts.joinToString(" • ") + ", $preferredName"
                }

                if (profile.autoSpeak) {
                    voiceEngine.speak(result.reply, langMode.speechLocale)
                }

                if (result.autoLaunch && result.actionType != ActionType.NONE) {
                    dispatchAction(result.actionType, result.actionTarget, result.actionPayload, result.actionTitle)
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(VM_TAG, "Voice AI request timed out", e)
                _assistantStatus.value = AssistantStatus.Error("Awaaz process karne mein time lag gaya, $preferredName. Dobara boliye.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(VM_TAG, "Voice AI turn failed", e)
                _assistantStatus.value = AssistantStatus.Error(
                    e.localizedMessage ?: "Awaaz samajhne mein problem aayi. Dobara try karein."
                )
            }
        }
    }

    fun createSystemSpeechIntent(): android.content.Intent {
        val lang = LanguageMode.fromRaw(currentProfile().languageMode).speechLocale
        return voiceEngine.createSystemSpeechIntent(lang)
    }

    fun onSystemSpeechResult(text: String) {
        val cleaned = text.trim()
        if (cleaned.isBlank()) return
        voiceEngine.clearError()
        sendCommand(cleaned, fromVoice = true)
    }

    fun reinitializeTts() {
        voiceEngine.reinitializeTts()
    }

    fun openTtsSettings(context: Context) {
        VoiceEngine.openTtsSettings(context)
    }

    fun testMicListening() {
        startVoiceListening()
    }

    fun setMicBoost(multiplier: Float) {
        directRecorder.setManualBoost(multiplier)
    }

    fun playLastMicRecording() {
        viewModelScope.launch {
            directRecorder.playLastClip()
                .onSuccess {
                    _bannerMessage.value = "Last recording played: ${directRecorder.lastCaptureInfo.value}"
                }
                .onFailure {
                    _bannerMessage.value = it.localizedMessage ?: "Pehle ek baar mic se boliye."
                }
        }
    }

    fun selectVoiceStyle(style: JarvisVoiceStyle) {
        voiceEngine.applyStyle(style)
    }

    fun updateVoicePitch(pitch: Float) {
        voiceEngine.updatePitch(pitch)
    }

    fun updateVoiceRate(rate: Float) {
        voiceEngine.updateRate(rate)
    }

    fun testJarvisVoice() {
        val profile = currentProfile()
        val lang = LanguageMode.fromRaw(profile.languageMode).speechLocale
        voiceEngine.testJarvisVoice(profile.preferredName.ifBlank { "Karan Sir" }, lang)
    }

    fun toggleVoiceLock(enabled: Boolean) {
        voiceLockEngine.setEnabled(enabled)
    }

    fun setVoiceLockStrictness(strictness: VoiceLockStrictness) {
        voiceLockEngine.setStrictness(strictness)
    }

    fun setVoiceLockSessionWindow(seconds: Int) {
        voiceLockEngine.setSessionWindowSec(seconds)
    }

    fun lockVoiceSessionNow() {
        voiceLockEngine.lockNow()
        _bannerMessage.value = "Voice Lock sealed, ${currentProfile().preferredName.ifBlank { "Karan Sir" }}."
    }

    fun recordVoiceEnrollmentSample() {
        viewModelScope.launch {
            voiceLockEngine.recordEnrollmentSample()
                .onSuccess { count ->
                    if (count >= 3) {
                        val profile = currentProfile()
                        val lang = LanguageMode.fromRaw(profile.languageMode).speechLocale
                        voiceEngine.speak(
                            "Voice Lock activate ho gaya hai, ${profile.preferredName.ifBlank { "Karan Sir" }}. Ab main sirf aapki aawaz sununga.",
                            lang,
                        )
                    }
                }
        }
    }

    fun resetVoiceEnrollment() {
        voiceLockEngine.resetPendingEnrollment()
    }

    fun clearVoiceprint() {
        voiceLockEngine.clearVoiceprint()
        _bannerMessage.value = "Voiceprint deleted from device."
    }

    fun stopVoiceListening() {
        directRecorder.requestStop()
        voiceEngine.stopListening()
    }

    fun cancelVoiceListening() {
        directRecorder.requestCancel()
        voiceEngine.stopListening()
    }

    fun speakText(text: String) {
        val lang = LanguageMode.fromRaw(currentProfile().languageMode).speechLocale
        voiceEngine.speak(text, lang)
    }

    fun stopSpeaking() {
        voiceEngine.stopSpeaking()
    }

    fun speakDailyBriefing() {
        val profile = currentProfile()
        val pending = currentTasks().filter { !it.completed }
        val urgent = pending.filter { TaskPriority.fromRaw(it.priority) == TaskPriority.HIGH }
        val shopping = pending.filter { TaskCategory.fromRaw(it.category) == TaskCategory.SHOPPING }

        val briefing = buildString {
            append("Namaste ${profile.preferredName}. ")
            if (pending.isEmpty()) {
                append("Aaj koi pending kaam nahi hai. Aapka din shaandaar ho!")
            } else {
                append("Aapke paas ${pending.size} pending kaam hain. ")
                if (urgent.isNotEmpty()) {
                    append("Urgent priority par hai: ${urgent.take(2).joinToString(" aur ") { it.title }}. ")
                }
                if (shopping.isNotEmpty()) {
                    append("Aur yaad rakhna, aapko yeh lena hai: ${shopping.take(3).joinToString(", ") { it.title }}.")
                }
            }
        }
        speakText(briefing)
    }

    fun dispatchAction(type: ActionType, target: String, payload: String, title: String) {
        val result = ActionDispatcher.dispatch(appContext, type, target, payload, title)
        result.onSuccess { msg ->
            if (msg.isNotBlank()) _bannerMessage.value = msg
        }.onFailure { err ->
            _bannerMessage.value = err.localizedMessage ?: "Action open nahi ho saka."
        }
    }

    // --- Task CRUD ---

    fun addTask(title: String, notes: String, priority: TaskPriority, category: TaskCategory, dueLabel: String) {
        viewModelScope.launch {
            repository.addTask(currentUserId, title, notes, priority, category, dueLabel)
                .onSuccess { _bannerMessage.value = "Task save ho gaya, ${currentProfile().preferredName}." }
                .onFailure { _bannerMessage.value = it.localizedMessage ?: "Task save failed." }
        }
    }

    fun toggleTaskCompleted(task: AssistantTask) {
        viewModelScope.launch {
            repository.toggleTaskCompleted(currentUserId, task.id, !task.completed)
                .onFailure { _bannerMessage.value = it.localizedMessage ?: "Update failed." }
        }
    }

    fun cycleTaskPriority(task: AssistantTask) {
        val next = when (TaskPriority.fromRaw(task.priority)) {
            TaskPriority.LOW -> TaskPriority.MEDIUM
            TaskPriority.MEDIUM -> TaskPriority.HIGH
            TaskPriority.HIGH -> TaskPriority.LOW
        }
        viewModelScope.launch {
            repository.updateTaskPriority(currentUserId, task.id, next)
                .onFailure { _bannerMessage.value = it.localizedMessage ?: "Priority update failed." }
        }
    }

    fun deleteTask(taskId: String) {
        viewModelScope.launch {
            repository.deleteTask(currentUserId, taskId)
                .onFailure { _bannerMessage.value = it.localizedMessage ?: "Delete failed." }
        }
    }

    // --- Memory CRUD ---

    fun addMemory(content: String, category: MemoryCategory, pinned: Boolean) {
        viewModelScope.launch {
            repository.addMemory(currentUserId, content, category, MemorySource.MANUAL, pinned)
                .onSuccess { _bannerMessage.value = "Memory lock ho gayi, ${currentProfile().preferredName}." }
                .onFailure { _bannerMessage.value = it.localizedMessage ?: "Memory save failed." }
        }
    }

    fun toggleMemoryPinned(memory: MemoryEntry) {
        viewModelScope.launch {
            repository.toggleMemoryPinned(currentUserId, memory.id, !memory.pinned)
                .onFailure { _bannerMessage.value = it.localizedMessage ?: "Update failed." }
        }
    }

    fun deleteMemory(memoryId: String) {
        viewModelScope.launch {
            repository.deleteMemory(currentUserId, memoryId)
                .onFailure { _bannerMessage.value = it.localizedMessage ?: "Delete failed." }
        }
    }

    // --- Contacts CRUD ---

    fun addContact(name: String, relation: String, phone: String, email: String) {
        viewModelScope.launch {
            repository.addContact(currentUserId, name, relation, phone, email)
                .onSuccess { _bannerMessage.value = "Contact saved: $name" }
                .onFailure { _bannerMessage.value = it.localizedMessage ?: "Contact save failed." }
        }
    }

    fun deleteContact(contactId: String) {
        viewModelScope.launch {
            repository.deleteContact(currentUserId, contactId)
                .onFailure { _bannerMessage.value = it.localizedMessage ?: "Delete failed." }
        }
    }

    // --- Profile & Privacy ---

    fun updateSettings(preferredName: String, languageMode: LanguageMode, autoSpeak: Boolean, voiceEnabled: Boolean) {
        viewModelScope.launch {
            repository.updateProfile(currentUserId, preferredName, languageMode, autoSpeak, voiceEnabled)
                .onSuccess { _bannerMessage.value = "Settings updated, ${preferredName.ifBlank { "Karan Sir" }}." }
                .onFailure { _bannerMessage.value = it.localizedMessage ?: "Settings update failed." }
        }
    }

    fun clearChatHistory() {
        viewModelScope.launch {
            repository.clearCollection(currentUserId, "messages")
                .onSuccess { _bannerMessage.value = "Chat history clear ho gayi." }
                .onFailure { _bannerMessage.value = it.localizedMessage ?: "Clear failed." }
        }
    }

    fun clearAllMemories() {
        viewModelScope.launch {
            repository.clearCollection(currentUserId, "memories")
                .onSuccess { _bannerMessage.value = "Saari memories clear ho gayin." }
                .onFailure { _bannerMessage.value = it.localizedMessage ?: "Clear failed." }
        }
    }

    // --- Smart Reply Composer ---

    fun updateDraftChannel(channel: String) {
        _draftState.value = _draftState.value.copy(channel = channel, error = null)
    }

    fun updateDraftTone(tone: String) {
        _draftState.value = _draftState.value.copy(tone = tone, error = null)
    }

    fun updateDraftIncoming(text: String) {
        _draftState.value = _draftState.value.copy(incoming = text, error = null)
    }

    fun updateDraftOutput(text: String) {
        _draftState.value = _draftState.value.copy(draft = text)
    }

    fun generateSmartReply() {
        val current = _draftState.value
        if (current.incoming.isBlank() || current.generating) return
        val profile = currentProfile()
        val lang = LanguageMode.fromRaw(profile.languageMode)

        viewModelScope.launch {
            _draftState.value = current.copy(generating = true, draft = "", error = null)
            try {
                val finalDraft = aiService.draftSmartReply(
                    channel = current.channel,
                    incomingMessage = current.incoming,
                    tone = current.tone,
                    preferredName = profile.preferredName.ifBlank { "Karan Sir" },
                    languageMode = lang,
                ) { partial ->
                    _draftState.value = _draftState.value.copy(draft = partial)
                }
                _draftState.value = _draftState.value.copy(draft = finalDraft, generating = false)
            } catch (e: TimeoutCancellationException) {
                _draftState.value = _draftState.value.copy(
                    generating = false,
                    error = "Draft timeout ho gaya. Dobara try karein."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _draftState.value = _draftState.value.copy(
                    generating = false,
                    error = e.localizedMessage ?: "Draft generate nahi ho saka."
                )
            }
        }
    }

    fun dismissBanner() {
        _bannerMessage.value = null
    }

    fun dismissAssistantError() {
        if (_assistantStatus.value is AssistantStatus.Error) {
            _assistantStatus.value = AssistantStatus.Idle
        }
    }

    fun dismissVoiceError() {
        _directVoiceError.value = null
        voiceEngine.clearError()
    }

    override fun onCleared() {
        super.onCleared()
        voiceEngine.release()
    }
}
