package com.wifiknowledge.app.data

import android.content.Context
import org.json.JSONArray
import java.io.File

/** Tiny atomic JSON file. App-private storage; deleted by "Delete local data". */
class JsonFileStore(ctx: Context, name: String) {
  private val file = File(ctx.filesDir, "$name.json")

  @Synchronized fun read(): JSONArray = try { JSONArray(file.readText()) } catch (_: Exception) { JSONArray() }

  @Synchronized fun write(a: JSONArray) {
    val tmp = File(file.path + ".tmp")
    tmp.writeText(a.toString())
    if (!tmp.renameTo(file)) { file.writeText(a.toString()); tmp.delete() }
  }

  @Synchronized fun delete() { file.delete() }
}

fun org.json.JSONArray.strings(): List<String> = (0 until length()).map { optString(it) }
fun org.json.JSONArray.ints(): List<Int> = (0 until length()).map { optInt(it) }
fun org.json.JSONArray.longs(): List<Long> = (0 until length()).map { optLong(it) }
fun <T> Iterable<T>.toJsonArray(f: (T) -> Any): org.json.JSONArray = org.json.JSONArray().also { a -> forEach { a.put(f(it)) } }
