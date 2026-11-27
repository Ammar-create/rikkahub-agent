package me.rerere.ai.provider.providers.ninerouter

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import me.rerere.ai.provider.Modality
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ModelAbility
import me.rerere.ai.provider.ModelType
import me.rerere.ai.provider.ProviderSetting
import me.rerere.workspace.WorkspaceManager
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.Instant
import java.time.OffsetDateTime
import java.util.concurrent.TimeUnit
import kotlin.uuid.Uuid

private const val TAG = "NineRouterService"

const val NINEROUTER_PORT = 20128
const val NINEROUTER_BASE_URL = "http://127.0.0.1:20128/v1"
const val NINEROUTER_DEFAULT_HOST = "127.0.0.1"
private const val NINEROUTER_DB_PATH = "/root/.9router/db/data.sqlite"

enum class NineRouterStatus {
    ONLINE,
    STOPPED,
    NOT_INSTALLED,
    NO_WORKSPACE,
}

@Serializable
data class NineRouterState(
    val status: NineRouterStatus = NineRouterStatus.NOT_INSTALLED,
    val pids: List<Int> = emptyList(),
    val ramMb: Int? = null,
    val currentVersion: String? = null,
    val latestVersion: String? = null,
    val hasUpdate: Boolean = false,
    val requiresApiKey: Boolean = false,
)

@Serializable
data class NineRouterRequestLog(
    val id: Long,
    val timestamp: String,
    val provider: String,
    val model: String,
    val promptTokens: Int,
    val completionTokens: Int,
    val status: String,
    val latencyMs: Long? = null,
)

@Serializable
data class ProviderAccountQuota(
    val id: String,
    val provider: String,
    val displayName: String,
    val isActive: Boolean,
    val status: String,
    val lockedModels: List<String> = emptyList(),
    val requestsLast5h: Int = 0,
    val tokensLast5h: Long = 0L,
    val fiveHourResetCountdown: String = "Ready",
    val requestsLast24h: Int = 0,
    val tokensLast24h: Long = 0L,
    val requestsLast7d: Int = 0,
    val tokensLast7d: Long = 0L,
    val lastUsedTimestamp: String? = null,
)

@Serializable
data class NineRouterMultiQuotaSummary(
    val totalConnections: Int = 0,
    val activeConnections: Int = 0,
    val totalRequests5h: Int = 0,
    val totalRequests24h: Int = 0,
    val totalRequests7d: Int = 0,
    val totalTokens24h: Long = 0L,
    val accounts: List<ProviderAccountQuota> = emptyList(),
    val errorMessage: String? = null,
    val isDatabaseMissing: Boolean = false,
)

class NineRouterService(
    private val workspaceManager: WorkspaceManager,
    private val client: OkHttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var activeBackgroundId: String? = null

    private val fastProbeClient by lazy {
        client.newBuilder()
            .connectTimeout(500, TimeUnit.MILLISECONDS)
            .readTimeout(500, TimeUnit.MILLISECONDS)
            .callTimeout(800, TimeUnit.MILLISECONDS)
            .build()
    }

    fun isNineRouter(provider: ProviderSetting?): Boolean {
        if (provider == null) return false
        if (provider is ProviderSetting.NineRouter) return true
        if (provider is ProviderSetting.OpenAI) {
            val url = provider.baseUrl.lowercase()
            if (url.contains(":20128") || provider.name.equals("9Router", ignoreCase = true)) {
                return true
            }
        }
        return false
    }

    private fun normalizeBaseUrl(baseUrl: String): String {
        return baseUrl.trim().trimEnd('/').ifBlank { NINEROUTER_BASE_URL }
    }

    private fun resolveVersionUrl(baseUrl: String): String {
        val parsed = normalizeBaseUrl(baseUrl).toHttpUrlOrNull()
        return if (parsed != null) {
            parsed.newBuilder()
                .encodedPath("/api/version")
                .query(null)
                .fragment(null)
                .build()
                .toString()
        } else {
            "http://127.0.0.1:$NINEROUTER_PORT/api/version"
        }
    }

    private fun resolvePort(baseUrl: String): Int {
        return normalizeBaseUrl(baseUrl).toHttpUrlOrNull()?.port ?: NINEROUTER_PORT
    }

    private fun probeEndpoint(baseUrl: String, apiKey: String): Pair<Boolean, Boolean> {
        val normalized = normalizeBaseUrl(baseUrl)
        return runCatching {
            val req = Request.Builder()
                .url("$normalized/models")
                .apply {
                    if (apiKey.isNotBlank()) {
                        header("Authorization", "Bearer $apiKey")
                    }
                }
                .get()
                .build()
            fastProbeClient.newCall(req).execute().use { response ->
                val code = response.code
                val online = response.isSuccessful || code == 401 || code == 403
                val requiresKey = code == 401 || code == 403
                online to requiresKey
            }
        }.getOrDefault(false to false)
    }

    suspend fun isOnline(
        baseUrl: String = NINEROUTER_BASE_URL,
        apiKey: String = "",
    ): Boolean = withContext(Dispatchers.IO) {
        probeEndpoint(baseUrl, apiKey).first
    }

    private fun isBinaryInstalled(root: String): Boolean {
        val cmdOk = runCatching {
            workspaceManager.executeCommand(
                root = root,
                command = "command -v 9router >/dev/null 2>&1",
                timeoutMillis = 3000L,
            ).exitCode == 0
        }.getOrDefault(false)
        if (cmdOk) return true

        return runCatching {
            workspaceManager.resolveRootfsFile(root, "/usr/local/bin/9router").exists() ||
                workspaceManager.resolveRootfsFile(root, "/usr/bin/9router").exists()
        }.getOrDefault(false)
    }

    suspend fun checkStatus(
        baseUrl: String = NINEROUTER_BASE_URL,
        apiKey: String = "",
    ): NineRouterState = withContext(Dispatchers.IO) {
        val (online, requiresApiKey) = probeEndpoint(baseUrl, apiKey)
        val root = resolveRoot()

        if (online) {
            var currentVer: String? = null
            var latestVer: String? = null
            var hasUpdate = false
            var pids = emptyList<Int>()
            var ramMb: Int? = null

            runCatching {
                val req = Request.Builder()
                    .url(resolveVersionUrl(baseUrl))
                    .apply {
                        if (apiKey.isNotBlank()) {
                            header("Authorization", "Bearer $apiKey")
                        }
                    }
                    .get()
                    .build()
                fastProbeClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string().orEmpty()
                        val parsed = json.parseToJsonElement(body).jsonObject
                        currentVer = parsed["currentVersion"]?.jsonPrimitive?.contentOrNull
                        latestVer = parsed["latestVersion"]?.jsonPrimitive?.contentOrNull
                        hasUpdate = parsed["hasUpdate"]?.jsonPrimitive?.booleanOrNull == true
                    }
                }
            }

            if (root != null) {
                runCatching {
                    val res = workspaceManager.executeCommand(
                        root = root,
                        command = "ps -eo pid,rss,args | grep -i 9router | grep -v grep",
                        timeoutMillis = 2000L,
                    )
                    if (res.exitCode == 0 && res.stdout.isNotBlank()) {
                        val foundPids = mutableListOf<Int>()
                        var totalRssKb = 0L
                        res.stdout.lineSequence()
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .forEach { line ->
                                val parts = line.split(Regex("\\s+"), limit = 3)
                                val pid = parts.getOrNull(0)?.toIntOrNull()
                                val rssKb = parts.getOrNull(1)?.toLongOrNull() ?: 0L
                                if (pid != null) foundPids += pid
                                totalRssKb += rssKb
                            }
                        pids = foundPids
                        if (totalRssKb > 0L) {
                            ramMb = (totalRssKb / 1024L).toInt()
                        }
                    }
                }
            }

            return@withContext NineRouterState(
                status = NineRouterStatus.ONLINE,
                pids = pids,
                ramMb = ramMb,
                currentVersion = currentVer,
                latestVersion = latestVer,
                hasUpdate = hasUpdate,
                requiresApiKey = requiresApiKey,
            )
        }

        if (root == null) {
            return@withContext NineRouterState(status = NineRouterStatus.NO_WORKSPACE)
        }

        if (isBinaryInstalled(root)) {
            val currentVer = runCatching {
                val res = workspaceManager.executeCommand(
                    root = root,
                    command = "9router --version",
                    timeoutMillis = 2000L,
                )
                if (res.exitCode == 0) {
                    res.stdout.lineSequence()
                        .firstOrNull { it.isNotBlank() }
                        ?.trim()
                        ?.removePrefix("v")
                        ?.takeIf { it.isNotBlank() }
                } else {
                    null
                }
            }.getOrNull()
            return@withContext NineRouterState(
                status = NineRouterStatus.STOPPED,
                currentVersion = currentVer,
            )
        }

        NineRouterState(status = NineRouterStatus.NOT_INSTALLED)
    }

    suspend fun install(onProgress: (String) -> Unit = {}): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val root = resolveRoot()
                ?: error("Set up a Linux Workspace first in Extensions → Workspace.")

            onProgress("Checking Node.js and npm...")
            val nodeCheck = workspaceManager.executeCommand(
                root = root,
                command = "command -v node >/dev/null 2>&1 && command -v npm >/dev/null 2>&1",
                timeoutMillis = 5000L,
            )

            if (nodeCheck.exitCode != 0) {
                onProgress("Installing Node.js & npm...")
                val installNodeCmd = "if command -v apk >/dev/null 2>&1; then apk add --no-cache nodejs npm; " +
                    "elif command -v apt-get >/dev/null 2>&1; then apt-get update && apt-get install -y nodejs npm; " +
                    "else echo 'No supported package manager (apk/apt-get) found' >&2; exit 1; fi"
                val nodeInstall = workspaceManager.executeCommand(
                    root = root,
                    command = installNodeCmd,
                    timeoutMillis = 180_000L,
                )
                if (nodeInstall.exitCode != 0) {
                    val tail = (nodeInstall.stderr.ifBlank { nodeInstall.stdout }).takeLast(400).trim()
                    error("Failed to install Node.js/npm (exit ${nodeInstall.exitCode}): $tail")
                }
            }

            onProgress("Installing 9Router package...")
            val npmInstall = workspaceManager.executeCommand(
                root = root,
                command = "npm install -g 9router",
                timeoutMillis = 240_000L,
            )
            if (npmInstall.exitCode != 0) {
                val tail = (npmInstall.stderr.ifBlank { npmInstall.stdout }).takeLast(400).trim()
                error("npm install -g 9router failed (exit ${npmInstall.exitCode}): $tail")
            }

            onProgress("Verifying 9Router installation...")
            val verify = workspaceManager.executeCommand(
                root = root,
                command = "command -v 9router",
                timeoutMillis = 5000L,
            )
            if (verify.exitCode != 0 && !isBinaryInstalled(root)) {
                val tail = (verify.stderr.ifBlank { verify.stdout }).takeLast(300).trim()
                error("9router binary not found after install: $tail")
            }
        }
    }

    suspend fun start(
        baseUrl: String = NINEROUTER_BASE_URL,
        apiKey: String = "",
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (probeEndpoint(baseUrl, apiKey).first) {
                return@runCatching
            }

            val root = resolveRoot()
                ?: error("Workspace Linux environment not set up.")

            if (!isBinaryInstalled(root)) {
                error("9Router is not installed. Tap Install 9Router first.")
            }

            val port = resolvePort(baseUrl)
            Log.i(TAG, "Starting 9Router background process in root=$root on port=$port")
            val bg = workspaceManager.startBackground(
                root = root,
                command = "PORT=$port HOSTNAME=0.0.0.0 9router",
            )
            activeBackgroundId = bg.id

            val deadline = System.currentTimeMillis() + 25_000L
            while (System.currentTimeMillis() < deadline) {
                delay(500)
                if (probeEndpoint(baseUrl, apiKey).first) {
                    Log.i(TAG, "9Router booted and is online (bg=${bg.id})")
                    return@runCatching
                }
                val bgStatus = workspaceManager.backgroundStatus(root, bg.id)
                if (bgStatus != null && !bgStatus.running) {
                    val detail = (bgStatus.stderr.ifBlank { bgStatus.stdout }).takeLast(400).trim()
                    error("9Router exited early (code ${bgStatus.exitCode}): $detail")
                }
            }

            val bgStatus = workspaceManager.backgroundStatus(root, bg.id)
            val tail = bgStatus?.let {
                (it.stderr.ifBlank { it.stdout }).takeLast(400).trim()
            }.orEmpty()
            val exitInfo = bgStatus?.exitCode?.let { " (exit $it)" }.orEmpty()
            error(
                buildString {
                    append("9Router did not respond within 25s$exitInfo")
                    if (tail.isNotBlank()) append(": $tail")
                }
            )
        }
    }

    suspend fun stop(baseUrl: String = NINEROUTER_BASE_URL): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val root = resolveRoot() ?: error("No workspace found.")
            Log.i(TAG, "Stopping 9Router in root: $root")

            activeBackgroundId?.let { id ->
                runCatching { workspaceManager.killBackground(root, id) }
                activeBackgroundId = null
            }

            workspaceManager.executeCommand(
                root = root,
                command = "pkill -f \"9router\" || true",
                timeoutMillis = 5000L,
            )

            val deadline = System.currentTimeMillis() + 3000L
            while (System.currentTimeMillis() < deadline) {
                if (!probeEndpoint(baseUrl, "").first) {
                    return@runCatching
                }
                delay(250)
            }
        }
    }

    suspend fun update(
        baseUrl: String = NINEROUTER_BASE_URL,
        apiKey: String = "",
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val root = resolveRoot() ?: error("No workspace found.")
            if (probeEndpoint(baseUrl, apiKey).first) {
                stop(baseUrl).getOrThrow()
            }

            Log.i(TAG, "Updating 9Router in root: $root")
            val res = workspaceManager.executeCommand(
                root = root,
                command = "npm install -g 9router@latest",
                timeoutMillis = 240_000L,
            )
            if (res.exitCode != 0) {
                val tail = (res.stderr.ifBlank { res.stdout }).takeLast(400).trim()
                error("Update failed (exit ${res.exitCode}): $tail")
            }

            start(baseUrl, apiKey).getOrThrow()
        }
    }

    suspend fun fetchModels(
        baseUrl: String = NINEROUTER_BASE_URL,
        apiKey: String = "",
    ): List<Model> = withContext(Dispatchers.IO) {
        val normalized = normalizeBaseUrl(baseUrl)
        val req = Request.Builder()
            .url("$normalized/models")
            .apply {
                if (apiKey.isNotBlank()) {
                    header("Authorization", "Bearer $apiKey")
                }
            }
            .get()
            .build()

        client.newCall(req).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                error("Failed to fetch 9Router models: ${resp.code} $bodyStr")
            }

            val jsonEl = json.parseToJsonElement(bodyStr).jsonObject
            val dataArray = jsonEl["data"]?.jsonArray ?: return@withContext emptyList()

            dataArray.mapNotNull { element ->
                val obj = element.jsonObject
                val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val ownedBy = obj["owned_by"]?.jsonPrimitive?.contentOrNull

                val upstreamTag = resolveUpstreamTag(id, ownedBy)
                val cleanName = if (id.contains("/")) id.substringAfter("/") else id
                val displayName = "[$upstreamTag] $cleanName"

                val caps = obj["capabilities"]?.jsonObject
                val vision = caps?.get("vision")?.jsonPrimitive?.booleanOrNull == true
                val tools = caps?.get("tools")?.jsonPrimitive?.booleanOrNull != false
                val reasoning = caps?.get("reasoning")?.jsonPrimitive?.booleanOrNull == true
                val imageOutput = caps?.get("imageOutput")?.jsonPrimitive?.booleanOrNull == true

                val inputModalities = buildList {
                    add(Modality.TEXT)
                    if (vision) add(Modality.IMAGE)
                }
                val outputModalities = buildList {
                    add(Modality.TEXT)
                    if (imageOutput) add(Modality.IMAGE)
                }
                val abilities = buildList {
                    if (tools) add(ModelAbility.TOOL)
                    if (reasoning) add(ModelAbility.REASONING)
                }

                Model(
                    id = Uuid.random(),
                    modelId = id,
                    displayName = displayName,
                    type = if (imageOutput) ModelType.IMAGE else ModelType.CHAT,
                    inputModalities = inputModalities,
                    outputModalities = outputModalities,
                    abilities = abilities,
                )
            }
        }
    }

    suspend fun fetchRecentRequests(limit: Int = 20): Result<List<NineRouterRequestLog>> = withContext(Dispatchers.IO) {
        runCatching {
            val root = resolveRoot()
                ?: error("Workspace Linux environment is not set up.")
            val dbFile = workspaceManager.resolveRootfsFile(root, NINEROUTER_DB_PATH)
            if (!dbFile.exists()) {
                error("9Router database not found yet. Start 9Router to initialize SQLite storage.")
            }

            SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY,
            ).use { db ->
                val tables = readTableNames(db)
                if ("usageHistory" !in tables) {
                    return@use emptyList()
                }

                val safeLimit = limit.coerceIn(1, 500)
                db.rawQuery(
                    "SELECT * FROM usageHistory ORDER BY id DESC LIMIT ?",
                    arrayOf(safeLimit.toString()),
                ).use { cursor ->
                    val list = mutableListOf<NineRouterRequestLog>()
                    while (cursor.moveToNext()) {
                        val metaStr = cursor.getStringOrNull("meta")
                        val latencyMs = metaStr?.let { rawMeta ->
                            runCatching {
                                val metaObj = json.parseToJsonElement(rawMeta).jsonObject
                                metaObj["latencyMs"]?.jsonPrimitive?.longOrNull
                                    ?: metaObj["duration"]?.jsonPrimitive?.longOrNull
                                    ?: metaObj["latency"]?.jsonPrimitive?.longOrNull
                            }.getOrNull()
                        }
                        list += NineRouterRequestLog(
                            id = cursor.getLongOrZero("id"),
                            timestamp = cursor.getStringOrNull("timestamp").orEmpty(),
                            provider = cursor.getStringOrNull("provider").orEmpty(),
                            model = cursor.getStringOrNull("model").orEmpty(),
                            promptTokens = cursor.getIntOrZero("promptTokens"),
                            completionTokens = cursor.getIntOrZero("completionTokens"),
                            status = cursor.getStringOrNull("status").orEmpty(),
                            latencyMs = latencyMs,
                        )
                    }
                    list
                }
            }
        }
    }

    suspend fun fetchMultiQuota(): NineRouterMultiQuotaSummary = withContext(Dispatchers.IO) {
        val root = resolveRoot()
            ?: return@withContext NineRouterMultiQuotaSummary(
                errorMessage = "Workspace Linux environment is not set up.",
                isDatabaseMissing = true,
            )

        val dbFile = workspaceManager.resolveRootfsFile(root, NINEROUTER_DB_PATH)
        if (!dbFile.exists()) {
            return@withContext NineRouterMultiQuotaSummary(
                errorMessage = "9Router database not found yet. Start 9Router and connect a provider in the Web Dashboard.",
                isDatabaseMissing = true,
            )
        }

        runCatching {
            SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY,
            ).use { db ->
                val tables = readTableNames(db)
                val nowMs = System.currentTimeMillis()
                val fiveHoursAgoMs = nowMs - 5L * 3600_000L
                val oneDayAgoMs = nowMs - 24L * 3600_000L
                val sevenDaysAgoMs = nowMs - 7L * 24L * 3600_000L

                val accountsMap = linkedMapOf<String, MutableAccountAccumulator>()
                val providerPrimaryAccount = mutableMapOf<String, String>()

                if ("providerConnections" in tables) {
                    db.rawQuery("SELECT * FROM providerConnections", null).use { cursor ->
                        while (cursor.moveToNext()) {
                            val id = cursor.getStringOrNull("id") ?: continue
                            val provider = cursor.getStringOrNull("provider").orEmpty().ifBlank { "unknown" }
                            val name = cursor.getStringOrNull("name")?.trim().orEmpty()
                            val email = cursor.getStringOrNull("email")?.trim().orEmpty()
                            val isActive = if (cursor.getColumnIndex("isActive") >= 0) {
                                cursor.getIntOrZero("isActive") != 0
                            } else {
                                true
                            }
                            val dataRaw = cursor.getStringOrNull("data")
                            val parsedData = dataRaw?.let { raw ->
                                runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                            }

                            val lockedModels = extractLockedModels(parsedData)
                            val rateLimited = isRateLimited(parsedData, nowMs)
                            val status = when {
                                !isActive -> "DISABLED"
                                rateLimited -> "RATE_LIMITED"
                                lockedModels.isNotEmpty() -> "LOCKED"
                                else -> "ACTIVE"
                            }

                            val displayName = name.ifBlank { email }.ifBlank { provider }
                            accountsMap[id] = MutableAccountAccumulator(
                                id = id,
                                provider = provider,
                                displayName = displayName,
                                isActive = isActive,
                                status = status,
                                lockedModels = lockedModels,
                            )

                            val existingPrimary = providerPrimaryAccount[provider]
                            if (existingPrimary == null || (isActive && accountsMap[existingPrimary]?.isActive == false)) {
                                providerPrimaryAccount[provider] = id
                            }
                        }
                    }
                }

                if ("usageHistory" in tables) {
                    db.rawQuery(
                        "SELECT * FROM usageHistory ORDER BY id DESC LIMIT 5000",
                        null,
                    ).use { cursor ->
                        while (cursor.moveToNext()) {
                            val tsStr = cursor.getStringOrNull("timestamp") ?: continue
                            val epochMs = parseIsoEpochMillis(tsStr) ?: continue
                            if (epochMs < sevenDaysAgoMs) continue

                            val provider = cursor.getStringOrNull("provider").orEmpty().ifBlank { "gateway" }
                            val connId = cursor.getStringOrNull("connectionId")?.takeIf { it.isNotBlank() }
                            val tokens = cursor.getLongOrZero("promptTokens") + cursor.getLongOrZero("completionTokens")

                            val targetKey = when {
                                connId != null && connId in accountsMap -> connId
                                provider in providerPrimaryAccount -> providerPrimaryAccount.getValue(provider)
                                else -> {
                                    val key = connId ?: "keyless:$provider"
                                    if (key !in accountsMap) {
                                        accountsMap[key] = MutableAccountAccumulator(
                                            id = key,
                                            provider = provider,
                                            displayName = "$provider (Gateway)",
                                            isActive = true,
                                            status = "ACTIVE",
                                        )
                                    }
                                    key
                                }
                            }

                            val acc = accountsMap.getValue(targetKey)
                            if (acc.lastUsedTimestamp == null) {
                                acc.lastUsedTimestamp = tsStr
                            }
                            if (epochMs >= fiveHoursAgoMs) {
                                acc.requestsLast5h += 1
                                acc.tokensLast5h += tokens
                                val prevEarliest = acc.earliest5hMs
                                if (prevEarliest == null || epochMs < prevEarliest) {
                                    acc.earliest5hMs = epochMs
                                }
                            }
                            if (epochMs >= oneDayAgoMs) {
                                acc.requestsLast24h += 1
                                acc.tokensLast24h += tokens
                            }
                            acc.requestsLast7d += 1
                            acc.tokensLast7d += tokens
                        }
                    }
                }

                val accounts = accountsMap.values
                    .map { it.toImmutable(nowMs) }
                    .sortedWith(
                        compareByDescending<ProviderAccountQuota> { it.isActive }
                            .thenByDescending { it.requestsLast24h }
                            .thenByDescending { it.requestsLast7d }
                            .thenBy { it.provider.lowercase() }
                    )

                NineRouterMultiQuotaSummary(
                    totalConnections = accounts.size,
                    activeConnections = accounts.count { it.isActive },
                    totalRequests5h = accounts.sumOf { it.requestsLast5h },
                    totalRequests24h = accounts.sumOf { it.requestsLast24h },
                    totalRequests7d = accounts.sumOf { it.requestsLast7d },
                    totalTokens24h = accounts.sumOf { it.tokensLast24h },
                    accounts = accounts,
                )
            }
        }.getOrElse { err ->
            Log.e(TAG, "Failed to read 9Router SQLite quota", err)
            NineRouterMultiQuotaSummary(
                errorMessage = "Failed to read 9Router database: ${err.message ?: "unknown error"}",
            )
        }
    }

    fun formatUpstreamError(rawMessage: String): String {
        val clean = rawMessage.trim()
        return if (clean.startsWith("[9Router:")) {
            clean
        } else {
            "[9Router: $clean]"
        }
    }

    private fun resolveRoot(): String? {
        val root = workspaceManager.findRootfsRoot() ?: return null
        return root.takeIf { workspaceManager.hasRootfs(it) }
    }

    private fun readTableNames(db: SQLiteDatabase): Set<String> {
        val tables = mutableSetOf<String>()
        db.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { cursor ->
            while (cursor.moveToNext()) {
                cursor.getString(0)?.let { tables += it }
            }
        }
        return tables
    }

    private fun extractLockedModels(dataObj: JsonObject?): List<String> {
        if (dataObj == null) return emptyList()
        return dataObj.entries.mapNotNull { (key, value) ->
            if (!key.startsWith("modelLock_")) return@mapNotNull null
            if (value is JsonNull) return@mapNotNull null
            val activeLock = when (value) {
                is JsonPrimitive -> {
                    val content = value.contentOrNull?.trim().orEmpty()
                    val boolVal = value.booleanOrNull
                    val numVal = value.longOrNull
                    when {
                        boolVal != null -> boolVal
                        numVal != null -> numVal > 0L
                        else -> content.isNotEmpty() && !content.equals("false", ignoreCase = true) && content != "0"
                    }
                }
                else -> true
            }
            if (activeLock) key.removePrefix("modelLock_") else null
        }.sorted()
    }

    private fun isRateLimited(dataObj: JsonObject?, nowMs: Long): Boolean {
        if (dataObj == null) return false
        val rateLimitedUntil = dataObj["rateLimitedUntil"]
        if (rateLimitedUntil != null && rateLimitedUntil !is JsonNull && rateLimitedUntil is JsonPrimitive) {
            val num = rateLimitedUntil.longOrNull
            if (num != null && num > nowMs) return true
            val str = rateLimitedUntil.contentOrNull
            if (!str.isNullOrBlank()) {
                val parsed = parseIsoEpochMillis(str)
                if (parsed == null || parsed > nowMs) return true
            }
        }
        val backoff = (dataObj["backoffLevel"] as? JsonPrimitive)?.intOrNull ?: 0
        if (backoff > 0) return true

        val testStatus = (dataObj["testStatus"] as? JsonPrimitive)?.contentOrNull?.lowercase().orEmpty()
        if (testStatus.contains("rate") || testStatus.contains("limit") || testStatus.contains("cooldown")) {
            return true
        }
        return false
    }

    private fun parseIsoEpochMillis(raw: String): Long? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return runCatching { Instant.parse(trimmed).toEpochMilli() }
            .recoverCatching { OffsetDateTime.parse(trimmed).toInstant().toEpochMilli() }
            .getOrNull()
    }

    private fun Cursor.getStringOrNull(columnName: String): String? {
        val idx = getColumnIndex(columnName)
        return if (idx < 0 || isNull(idx)) null else getString(idx)
    }

    private fun Cursor.getIntOrZero(columnName: String): Int {
        val idx = getColumnIndex(columnName)
        return if (idx < 0 || isNull(idx)) 0 else getInt(idx)
    }

    private fun Cursor.getLongOrZero(columnName: String): Long {
        val idx = getColumnIndex(columnName)
        return if (idx < 0 || isNull(idx)) 0L else getLong(idx)
    }

    private class MutableAccountAccumulator(
        val id: String,
        val provider: String,
        val displayName: String,
        val isActive: Boolean,
        val status: String,
        val lockedModels: List<String> = emptyList(),
        var requestsLast5h: Int = 0,
        var tokensLast5h: Long = 0L,
        var earliest5hMs: Long? = null,
        var requestsLast24h: Int = 0,
        var tokensLast24h: Long = 0L,
        var requestsLast7d: Int = 0,
        var tokensLast7d: Long = 0L,
        var lastUsedTimestamp: String? = null,
    ) {
        fun toImmutable(nowMs: Long): ProviderAccountQuota {
            val countdown = earliest5hMs?.let { earliest ->
                val remMs = (earliest + 5L * 3600_000L) - nowMs
                if (remMs > 0L) {
                    val h = remMs / 3600_000L
                    val m = (remMs % 3600_000L) / 60_000L
                    "Resets in ${h}h ${m}m"
                } else {
                    "Ready"
                }
            } ?: "Ready"

            return ProviderAccountQuota(
                id = id,
                provider = provider,
                displayName = displayName,
                isActive = isActive,
                status = status,
                lockedModels = lockedModels,
                requestsLast5h = requestsLast5h,
                tokensLast5h = tokensLast5h,
                fiveHourResetCountdown = countdown,
                requestsLast24h = requestsLast24h,
                tokensLast24h = tokensLast24h,
                requestsLast7d = requestsLast7d,
                tokensLast7d = tokensLast7d,
                lastUsedTimestamp = lastUsedTimestamp,
            )
        }
    }

    companion object {
        fun resolveUpstreamTag(modelId: String, ownedBy: String?): String {
            val lowerId = modelId.lowercase()
            val lowerOwner = ownedBy?.lowercase().orEmpty()
            return when {
                lowerOwner == "ag" || lowerOwner.contains("antigravity") || lowerId.startsWith("ag/") || lowerId.contains("antigravity") -> "Antigravity"
                lowerOwner == "bzl" || lowerOwner.contains("bazaarlink") || lowerId.startsWith("bzl/") || lowerId.contains("bazaarlink") -> "Bazaarlink"
                lowerOwner.contains("deepseek") || lowerId.startsWith("deepseek") -> "DeepSeek"
                lowerOwner == "aq" || lowerOwner.contains("aqua") || lowerId.startsWith("aq/") -> "Aqua"
                lowerOwner.contains("gemini") || lowerId.startsWith("gemini/") -> "Gemini"
                lowerOwner.contains("claude") || lowerId.startsWith("claude/") -> "Claude"
                lowerOwner.contains("openai") || lowerId.startsWith("openai/") -> "OpenAI"
                lowerOwner.contains("codex") || lowerId.startsWith("codex/") -> "Codex"
                lowerOwner.contains("mmf") || lowerOwner.contains("mimo") || lowerId.startsWith("mmf/") -> "MIMO"
                lowerOwner.isNotBlank() -> lowerOwner.replaceFirstChar { it.uppercase() }
                modelId.contains("/") -> modelId.substringBefore("/").replaceFirstChar { it.uppercase() }
                else -> "9Router"
            }
        }
    }
}
