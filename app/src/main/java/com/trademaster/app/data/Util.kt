package com.trademaster.app.data

import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Wait for a Google Play services Task without blocking the screen. */
suspend fun <T> Task<T>.await2(): T = suspendCancellableCoroutine { cont ->
    addOnCompleteListener { t ->
        if (t.isSuccessful) cont.resume(t.result)
        else cont.resumeWithException(t.exception ?: Exception("Request failed"))
    }
}

fun fmtPrice(p: Double): String = when {
    p.isNaN() -> "-"
    p >= 1000 -> String.format("%,.2f", p)
    p >= 1 -> String.format("%.4f", p)
    p >= 0.01 -> String.format("%.5f", p)
    else -> String.format("%.8f", p)
}
