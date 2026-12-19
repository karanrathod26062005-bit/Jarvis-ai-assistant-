package com.example.data

import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class VayuRepository(private val db: FirebaseFirestore) {

    private val auth = Firebase.auth

    private fun requireUserId(expectedUid: String): String {
        val current = auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google to continue.")
        check(current == expectedUid) { "Active account changed; refusing cross-user operation." }
        return current
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    // --- Real-time Observers ---

    fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid"
        emitAll(
            userDoc(uid).snapshots()
                .map { snapshot ->
                    snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error -> logFlowError(error, OperationType.GET, path, uid); throw error }
        )
    }

    fun observeTasks(userId: String): Flow<List<AssistantTask>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/tasks"
        emitAll(
            userDoc(uid).collection("tasks").snapshots()
                .map { snapshot ->
                    snapshot.toObjects(AssistantTask::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(
                            compareBy<AssistantTask> { it.completed }
                                .thenBy { TaskPriority.fromRaw(it.priority).sortWeight }
                                .thenByDescending { it.createdAt ?: Timestamp(0, 0) }
                        )
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, uid); throw error }
        )
    }

    fun observeMemories(userId: String): Flow<List<MemoryEntry>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/memories"
        emitAll(
            userDoc(uid).collection("memories").snapshots()
                .map { snapshot ->
                    snapshot.toObjects(MemoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(
                            compareByDescending<MemoryEntry> { it.pinned }
                                .thenByDescending { it.createdAt ?: Timestamp(0, 0) }
                        )
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, uid); throw error }
        )
    }

    fun observeMessages(userId: String): Flow<List<ChatMessage>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/messages"
        emitAll(
            userDoc(uid).collection("messages").snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, uid); throw error }
        )
    }

    fun observeContacts(userId: String): Flow<List<TrustedContact>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/contacts"
        emitAll(
            userDoc(uid).collection("contacts").snapshots()
                .map { snapshot ->
                    snapshot.toObjects(TrustedContact::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.name.lowercase() }
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, uid); throw error }
        )
    }

    private fun logFlowError(error: Throwable, op: OperationType, path: String, uid: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val toLog = firestoreError ?: (error as? Exception) ?: return
        if (auth.currentUser?.uid == uid) {
            handleFirestoreError(toLog, op, path)
        }
    }

    // --- Profile Mutations ---

    suspend fun ensureDefaultProfile(userId: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val snap = userDoc(uid).get().await()
            if (!snap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "preferredName" to "Karan Sir",
                    "languageMode" to LanguageMode.HINGLISH.name,
                    "autoSpeak" to true,
                    "voiceEnabled" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                userDoc(uid).set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProfile(
        userId: String,
        preferredName: String,
        languageMode: LanguageMode,
        autoSpeak: Boolean,
        voiceEnabled: Boolean,
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val cleanName = preferredName.trim().take(50).ifBlank { "Karan Sir" }
            userDoc(uid).update(
                mapOf(
                    "preferredName" to cleanName,
                    "languageMode" to languageMode.name,
                    "autoSpeak" to autoSpeak,
                    "voiceEnabled" to voiceEnabled,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Task Mutations ---

    suspend fun addTask(
        userId: String,
        title: String,
        notes: String = "",
        priority: TaskPriority = TaskPriority.MEDIUM,
        category: TaskCategory = TaskCategory.PERSONAL,
        dueLabel: String = "",
    ): Result<Unit> {
        var path = "users/$userId/tasks"
        return try {
            val uid = requireUserId(userId)
            val cleanTitle = title.trim().take(200)
            require(cleanTitle.isNotEmpty()) { "Task title cannot be empty." }
            val docRef = userDoc(uid).collection("tasks").document()
            path = docRef.path
            val payload = linkedMapOf<String, Any?>(
                "userId" to uid,
                "title" to cleanTitle,
                "notes" to notes.trim().take(500).ifBlank { null },
                "priority" to priority.name,
                "category" to category.name,
                "dueLabel" to dueLabel.trim().take(80).ifBlank { null },
                "completed" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleTaskCompleted(userId: String, taskId: String, completed: Boolean): Result<Unit> {
        val path = "users/$userId/tasks/$taskId"
        return try {
            val uid = requireUserId(userId)
            require(taskId.isNotBlank())
            userDoc(uid).collection("tasks").document(taskId).update(
                mapOf(
                    "completed" to completed,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateTaskPriority(userId: String, taskId: String, priority: TaskPriority): Result<Unit> {
        val path = "users/$userId/tasks/$taskId"
        return try {
            val uid = requireUserId(userId)
            require(taskId.isNotBlank())
            userDoc(uid).collection("tasks").document(taskId).update(
                mapOf(
                    "priority" to priority.name,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteTask(userId: String, taskId: String): Result<Unit> {
        val path = "users/$userId/tasks/$taskId"
        return try {
            val uid = requireUserId(userId)
            require(taskId.isNotBlank())
            userDoc(uid).collection("tasks").document(taskId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Memory Mutations ---

    suspend fun addMemory(
        userId: String,
        content: String,
        category: MemoryCategory = MemoryCategory.FACT,
        source: MemorySource = MemorySource.MANUAL,
        pinned: Boolean = false,
    ): Result<Unit> {
        var path = "users/$userId/memories"
        return try {
            val uid = requireUserId(userId)
            val clean = content.trim().take(400)
            require(clean.isNotEmpty()) { "Memory text cannot be empty." }
            val docRef = userDoc(uid).collection("memories").document()
            path = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "content" to clean,
                "category" to category.name,
                "source" to source.name,
                "pinned" to pinned,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleMemoryPinned(userId: String, memoryId: String, pinned: Boolean): Result<Unit> {
        val path = "users/$userId/memories/$memoryId"
        return try {
            val uid = requireUserId(userId)
            require(memoryId.isNotBlank())
            userDoc(uid).collection("memories").document(memoryId).update(
                mapOf(
                    "pinned" to pinned,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMemory(userId: String, memoryId: String): Result<Unit> {
        val path = "users/$userId/memories/$memoryId"
        return try {
            val uid = requireUserId(userId)
            require(memoryId.isNotBlank())
            userDoc(uid).collection("memories").document(memoryId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Message Mutations ---

    suspend fun addMessage(
        userId: String,
        role: MessageRole,
        text: String,
        actionType: ActionType = ActionType.NONE,
        actionTarget: String = "",
        actionPayload: String = "",
        actionTitle: String = "",
    ): Result<Unit> {
        var path = "users/$userId/messages"
        return try {
            val uid = requireUserId(userId)
            val cleanText = text.trim().take(4000)
            require(cleanText.isNotEmpty()) { "Message text cannot be empty." }
            val docRef = userDoc(uid).collection("messages").document()
            path = docRef.path
            val payload = linkedMapOf<String, Any?>(
                "userId" to uid,
                "role" to role.name,
                "text" to cleanText,
                "actionType" to if (actionType == ActionType.NONE) null else actionType.name,
                "actionTarget" to actionTarget.trim().take(300).ifBlank { null },
                "actionPayload" to actionPayload.trim().take(1500).ifBlank { null },
                "actionTitle" to actionTitle.trim().take(150).ifBlank { null },
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    // --- Contact Mutations ---

    suspend fun addContact(
        userId: String,
        name: String,
        relation: String = "",
        phone: String = "",
        email: String = "",
    ): Result<Unit> {
        var path = "users/$userId/contacts"
        return try {
            val uid = requireUserId(userId)
            val cleanName = name.trim().take(80)
            require(cleanName.isNotEmpty()) { "Contact name cannot be empty." }
            val docRef = userDoc(uid).collection("contacts").document()
            path = docRef.path
            val payload = linkedMapOf<String, Any?>(
                "userId" to uid,
                "name" to cleanName,
                "relation" to relation.trim().take(60).ifBlank { null },
                "phone" to phone.trim().take(30).ifBlank { null },
                "email" to email.trim().take(120).ifBlank { null },
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteContact(userId: String, contactId: String): Result<Unit> {
        val path = "users/$userId/contacts/$contactId"
        return try {
            val uid = requireUserId(userId)
            require(contactId.isNotBlank())
            userDoc(uid).collection("contacts").document(contactId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Privacy Vault Bulk Clears ---

    suspend fun clearCollection(userId: String, subcollection: String): Result<Unit> {
        val path = "users/$userId/$subcollection"
        return try {
            val uid = requireUserId(userId)
            val snapshot = userDoc(uid).collection(subcollection).get().await()
            if (snapshot.isEmpty) return Result.success(Unit)
            val chunks = snapshot.documents.chunked(400)
            for (chunk in chunks) {
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
