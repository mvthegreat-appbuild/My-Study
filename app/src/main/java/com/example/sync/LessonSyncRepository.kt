package com.example.sync

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class SyncOutcome(
  val updatedCount: Int,
  val totalLessons: Int,
  val indexUpdated: Boolean,
  val resolvedBaseUrl: String
)

class LessonSyncRepository(context: Context) {

  private val appContext = context.applicationContext
  private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
  private val syncDir = File(appContext.filesDir, "study_sync")

  private val client = OkHttpClient.Builder()
    .connectTimeout(12, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .followRedirects(true)
    .build()

  fun getSavedUrl(): String = prefs.getString(KEY_SYNC_URL, "") ?: ""

  fun isAutoSyncEnabled(): Boolean = prefs.getBoolean(KEY_AUTO_SYNC, true)

  fun getLastSyncedEpochMs(): Long = prefs.getLong(KEY_LAST_SYNC_MS, 0L)

  fun getLastLessonCount(): Int = prefs.getInt(KEY_LAST_COUNT, 0)

  fun saveSettings(url: String, autoSync: Boolean) {
    prefs.edit()
      .putString(KEY_SYNC_URL, url.trim())
      .putBoolean(KEY_AUTO_SYNC, autoSync)
      .apply()
  }

  fun resolveSyncedFile(relativePath: String): File? {
    val cleanRel = relativePath.trimStart('/')
    if (cleanRel.isEmpty() || cleanRel.contains("..")) return null
    val baseCanonical = syncDir.canonicalPath
    val target = File(syncDir, cleanRel)
    val targetCanonical = target.canonicalPath
    if (!targetCanonical.startsWith(baseCanonical + File.separator)) return null
    return if (target.exists() && target.isFile && target.length() > 0L) target else null
  }

  suspend fun clearSyncedCache() = withContext(Dispatchers.IO) {
    if (syncDir.exists()) {
      syncDir.deleteRecursively()
    }
    prefs.edit()
      .remove(KEY_LAST_SYNC_MS)
      .remove(KEY_LAST_COUNT)
      .apply()
  }

  suspend fun syncFromRemote(rawInputUrl: String): Result<SyncOutcome> = withContext(Dispatchers.IO) {
    val trimmed = rawInputUrl.trim()
    if (trimmed.isEmpty()) {
      return@withContext Result.failure(IllegalArgumentException("Please enter your GitHub or GitHub Pages URL."))
    }

    val candidates = buildCandidateBaseUrls(trimmed)
    if (candidates.isEmpty()) {
      return@withContext Result.failure(IllegalArgumentException("Please enter a valid https:// GitHub or GitHub Pages URL."))
    }

    var workingBase: String? = null
    var lessonsJsBytes: ByteArray? = null
    var lastError: String? = null

    for (base in candidates) {
      val fetchResult = downloadBytes("$base/lessons.js")
      if (fetchResult.isSuccess) {
        val bytes = fetchResult.getOrThrow()
        val text = bytes.toString(Charsets.UTF_8)
        if (text.contains("LESSONS")) {
          workingBase = base
          lessonsJsBytes = bytes
          break
        }
      } else {
        lastError = fetchResult.exceptionOrNull()?.message
      }
    }

    val baseUrl = workingBase
      ?: return@withContext Result.failure(
        IllegalStateException(
          lastError ?: "Could not find lessons.js at that link. Check the repository or GitHub Pages URL."
        )
      )

    val lessonsBytes = lessonsJsBytes!!
    val lessonsText = lessonsBytes.toString(Charsets.UTF_8)
    val lessonFiles = parseLessonFileNames(lessonsText)

    var updatedFiles = 0
    var indexUpdated = false

    if (writeIfChanged("lessons.js", lessonsBytes)) {
      updatedFiles++
    }

    // Sync index.html if available and valid
    val indexFetch = downloadBytes("$baseUrl/index.html")
    if (indexFetch.isSuccess) {
      val indexBytes = indexFetch.getOrThrow()
      val indexText = indexBytes.toString(Charsets.UTF_8)
      if (indexText.contains("lessons.js") && indexText.contains("<html", ignoreCase = true)) {
        if (writeIfChanged("index.html", indexBytes)) {
          updatedFiles++
          indexUpdated = true
        }
      }
    }

    // Sync every lesson listed in lessons.js
    for (fileName in lessonFiles) {
      val encodedPath = encodePathSegments("lessons/$fileName")
      val lessonFetch = downloadBytes("$baseUrl/$encodedPath")
      if (lessonFetch.isSuccess) {
        val lessonBytes = lessonFetch.getOrThrow()
        if (lessonBytes.isNotEmpty() && writeIfChanged("lessons/$fileName", lessonBytes)) {
          updatedFiles++
        }
      }
    }

    val now = System.currentTimeMillis()
    prefs.edit()
      .putString(KEY_SYNC_URL, trimmed)
      .putLong(KEY_LAST_SYNC_MS, now)
      .putInt(KEY_LAST_COUNT, lessonFiles.size)
      .apply()

    Result.success(
      SyncOutcome(
        updatedCount = updatedFiles,
        totalLessons = lessonFiles.size,
        indexUpdated = indexUpdated,
        resolvedBaseUrl = baseUrl
      )
    )
  }

  internal fun buildCandidateBaseUrls(input: String): List<String> {
    val withScheme = if (input.startsWith("http://") || input.startsWith("https://")) {
      input
    } else {
      "https://$input"
    }
    val uri = Uri.parse(withScheme)
    val host = uri.host?.lowercase() ?: return emptyList()
    val segments = uri.pathSegments.filter { it.isNotBlank() }

    // GitHub repository URL -> raw.githubusercontent.com candidates
    if (host == "github.com" || host == "www.github.com") {
      if (segments.size < 2) return emptyList()
      val owner = segments[0]
      val repo = segments[1].removeSuffix(".git")
      val explicitBranch = if (segments.size >= 4 && segments[2] == "tree") segments[3] else null
      val branches = listOfNotNull(explicitBranch, "main", "master").distinct()
      val out = mutableListOf<String>()
      for (branch in branches) {
        out += "https://raw.githubusercontent.com/$owner/$repo/$branch/app/src/main/assets"
        out += "https://raw.githubusercontent.com/$owner/$repo/$branch"
      }
      return out
    }

    // Direct URL (GitHub Pages, raw.githubusercontent.com, or custom static host)
    val cleanBase = withScheme
      .trimEnd('/')
      .removeSuffix("/index.html")
      .removeSuffix("/lessons.js")
      .trimEnd('/')

    val candidates = mutableListOf(
      cleanBase,
      "$cleanBase/app/src/main/assets"
    )

    // If GitHub Pages isn't enabled/updated yet, also fall back to raw repo assets
    if (host.endsWith(".github.io") && segments.isNotEmpty()) {
      val owner = host.removeSuffix(".github.io")
      val repo = segments[0]
      candidates += "https://raw.githubusercontent.com/$owner/$repo/main/app/src/main/assets"
      candidates += "https://raw.githubusercontent.com/$owner/$repo/master/app/src/main/assets"
    }

    return candidates.distinct()
  }

  internal fun parseLessonFileNames(lessonsJs: String): List<String> {
    val pattern = Regex(
      """\[\s*(['"])(?:\\.|(?!\1).)*\1\s*,\s*(['"])(?:\\.|(?!\2).)*\2\s*,\s*(['"])([^'"]+\.html?)\3""",
      RegexOption.IGNORE_CASE
    )
    return pattern.findAll(lessonsJs)
      .map { it.groupValues[4].trim() }
      .filter { it.isNotEmpty() && !it.contains("..") && !it.startsWith("/") }
      .distinct()
      .toList()
  }

  private fun downloadBytes(url: String): Result<ByteArray> {
    return try {
      val request = Request.Builder()
        .url(url)
        .header("Cache-Control", "no-cache")
        .build()
      client.newCall(request).execute().use { response ->
        if (!response.isSuccessful) {
          return Result.failure(IllegalStateException("HTTP ${response.code} for $url"))
        }
        val body = response.body?.bytes()
          ?: return Result.failure(IllegalStateException("Empty response from $url"))
        Result.success(body)
      }
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  private fun writeIfChanged(relativePath: String, newBytes: ByteArray): Boolean {
    val target = File(syncDir, relativePath)
    target.parentFile?.mkdirs()

    if (target.exists() && target.length() == newBytes.size.toLong()) {
      val existingHash = sha256(target.readBytes())
      val incomingHash = sha256(newBytes)
      if (existingHash == incomingHash) return false
    }

    val temp = File(target.parentFile, "${target.name}.tmp")
    temp.writeBytes(newBytes)
    if (target.exists()) target.delete()
    if (!temp.renameTo(target)) {
      target.writeBytes(newBytes)
      temp.delete()
    }
    return true
  }

  private fun sha256(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    return digest.joinToString("") { "%02x".format(it) }
  }

  private fun encodePathSegments(path: String): String {
    return path.split("/").joinToString("/") { segment ->
      Uri.encode(segment)
    }
  }

  companion object {
    private const val PREFS_NAME = "my_study_sync_prefs"
    private const val KEY_SYNC_URL = "sync_url"
    private const val KEY_AUTO_SYNC = "auto_sync"
    private const val KEY_LAST_SYNC_MS = "last_sync_ms"
    private const val KEY_LAST_COUNT = "last_lesson_count"
  }
}
