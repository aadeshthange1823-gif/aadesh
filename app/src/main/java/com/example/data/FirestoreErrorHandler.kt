package com.example.data

import android.util.Log

enum class OperationType {
    CREATE, UPDATE, DELETE, LIST, GET, WRITE
}

fun handleFirestoreError(error: Exception, operation: OperationType, path: String) {
    Log.e("LocalStore", "[$operation] $path failed: ${error.localizedMessage}", error)
}

fun friendlyErrorMessage(error: Throwable?): String {
    if (error == null) return "Something went wrong. Please try again."
    return error.localizedMessage?.takeIf { it.isNotBlank() }
        ?: "Unable to complete action. Please try again."
}
