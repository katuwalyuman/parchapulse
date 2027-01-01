package com.example.core

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException

enum class OperationType { CREATE, UPDATE, DELETE, LIST, WRITE }

/** Logs what failed without the account or document it belonged to. */
fun handleFirestoreError(exception: Throwable, operationType: OperationType, path: String) {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception
    val reason = (rootError as? FirebaseFirestoreException)?.code?.name ?: rootError.javaClass.simpleName
    Log.e("FirestoreError", "$operationType ${path.substringBefore('/')} failed: $reason")
}

fun Throwable.friendlyFirestoreMessage(strings: AppStrings): String {
    val code = generateSequence(this) { it.cause }
        .filterIsInstance<FirebaseFirestoreException>()
        .firstOrNull()
        ?.code
    return when (code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED,
        FirebaseFirestoreException.Code.UNAUTHENTICATED,
        -> strings.errorPermission
        FirebaseFirestoreException.Code.UNAVAILABLE -> strings.errorOffline
        FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED -> strings.errorBusy
        else -> strings.errorOther
    }
}
