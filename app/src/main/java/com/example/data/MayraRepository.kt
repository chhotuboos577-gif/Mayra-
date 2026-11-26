package com.example.data

import android.content.Context
import com.example.R
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.example.model.AssistantMessage
import com.example.model.AssistantTask
import com.example.model.AutomationRoutine
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlin.coroutines.cancellation.CancellationException

class MayraRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeTasks(userId: String): Flow<List<AssistantTask>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user changed." }
        val path = "users/$userId/tasks"
        emitAll(
            db.collection("users").document(userId).collection("tasks")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AssistantTask::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    logStreamErrorIfActive(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeRoutines(userId: String): Flow<List<AutomationRoutine>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user changed." }
        val path = "users/$userId/routines"
        emitAll(
            db.collection("users").document(userId).collection("routines")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AutomationRoutine::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    logStreamErrorIfActive(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeMessages(userId: String): Flow<List<AssistantMessage>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user changed." }
        val path = "users/$userId/messages"
        emitAll(
            db.collection("users").document(userId).collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AssistantMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    logStreamErrorIfActive(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    suspend fun addTask(
        userId: String,
        title: String,
        details: String,
        kind: String,
        priority: String,
        dueLabel: String?
    ): Result<Unit> {
        var docPath = "users/$userId/tasks"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user write rejected." }
            val cleanTitle = title.trim().take(140)
            require(cleanTitle.isNotEmpty()) { "Task title cannot be empty." }
            val cleanDetails = details.trim().take(1000)
            val validKind = if (kind == "NOTE") "NOTE" else "TASK"
            val validPriority = if (priority in listOf("HIGH", "NORMAL", "LOW")) priority else "NORMAL"
            val cleanDue = dueLabel?.trim()?.takeIf { it.isNotEmpty() }?.take(60)

            val docRef = db.collection("users").document(uid).collection("tasks").document()
            docPath = docRef.path

            val payload = mapOf(
                "userId" to uid,
                "title" to cleanTitle,
                "details" to cleanDetails,
                "kind" to validKind,
                "priority" to validPriority,
                "completed" to false,
                "dueLabel" to cleanDue,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleTaskCompleted(userId: String, taskId: String, completed: Boolean): Result<Unit> {
        val docPath = "users/$userId/tasks/$taskId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user write rejected." }
            require(taskId.isNotBlank()) { "Task ID required." }
            db.collection("users").document(uid).collection("tasks").document(taskId)
                .update(
                    mapOf(
                        "completed" to completed,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteTask(userId: String, taskId: String): Result<Unit> {
        val docPath = "users/$userId/tasks/$taskId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user delete rejected." }
            require(taskId.isNotBlank()) { "Task ID required." }
            db.collection("users").document(uid).collection("tasks").document(taskId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addRoutine(
        userId: String,
        title: String,
        triggerPhrase: String,
        summary: String,
        stepPrompts: List<String>
    ): Result<Unit> {
        var docPath = "users/$userId/routines"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user write rejected." }
            val cleanTitle = title.trim().take(100)
            val cleanTrigger = triggerPhrase.trim().take(120).ifEmpty { cleanTitle }
            val cleanSummary = summary.trim().take(300)
            require(cleanTitle.isNotEmpty()) { "Routine title cannot be empty." }
            val boundedSteps = stepPrompts
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .take(10)

            val docRef = db.collection("users").document(uid).collection("routines").document()
            docPath = docRef.path

            val payload = mapOf(
                "userId" to uid,
                "title" to cleanTitle,
                "triggerPhrase" to cleanTrigger,
                "summary" to cleanSummary,
                "stepPrompts" to boundedSteps,
                "runCount" to 0L,
                "active" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun incrementRoutineRunCount(userId: String, routineId: String): Result<Unit> {
        val docPath = "users/$userId/routines/$routineId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user write rejected." }
            require(routineId.isNotBlank()) { "Routine ID required." }
            db.collection("users").document(uid).collection("routines").document(routineId)
                .update(
                    mapOf(
                        "runCount" to FieldValue.increment(1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleRoutineActive(userId: String, routineId: String, active: Boolean): Result<Unit> {
        val docPath = "users/$userId/routines/$routineId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user write rejected." }
            require(routineId.isNotBlank()) { "Routine ID required." }
            db.collection("users").document(uid).collection("routines").document(routineId)
                .update(
                    mapOf(
                        "active" to active,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteRoutine(userId: String, routineId: String): Result<Unit> {
        val docPath = "users/$userId/routines/$routineId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user delete rejected." }
            require(routineId.isNotBlank()) { "Routine ID required." }
            db.collection("users").document(uid).collection("routines").document(routineId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addMessage(
        userId: String,
        role: String,
        text: String,
        intentSummary: String? = null,
        stepSummaries: List<String> = emptyList()
    ): Result<String> {
        var docPath = "users/$userId/messages"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user write rejected." }
            val cleanRole = if (role == "MAYRA") "MAYRA" else "USER"
            val cleanText = text.trim().take(4000)
            require(cleanText.isNotEmpty()) { "Message text cannot be empty." }
            val cleanIntent = intentSummary?.trim()?.takeIf { it.isNotEmpty() }?.take(200)
            val boundedSteps = stepSummaries.map { it.trim().take(140) }.filter { it.isNotEmpty() }.take(10)

            val docRef = db.collection("users").document(uid).collection("messages").document()
            docPath = docRef.path

            val payload = mapOf(
                "userId" to uid,
                "role" to cleanRole,
                "text" to cleanText,
                "intentSummary" to cleanIntent,
                "stepSummaries" to boundedSteps,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearMessages(userId: String): Result<Unit> {
        val collectionPath = "users/$userId/messages"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user delete rejected." }
            val snapshot = db.collection("users").document(uid).collection("messages").get().await()
            val batch = db.batch()
            snapshot.documents.forEach { batch.delete(it.reference) }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, collectionPath)
            Result.failure(e)
        }
    }

    private fun logStreamErrorIfActive(
        error: Throwable,
        operationType: OperationType,
        path: String,
        expectedUid: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }
}
