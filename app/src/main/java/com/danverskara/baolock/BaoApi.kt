package com.danverskara.baolock

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class BaoException(val code: Int, msg: String) : Exception(msg)

data class SealStatus(
    val initialized: Boolean, val sealed: Boolean, val t: Int, val n: Int,
    val progress: Int, val version: String, val clusterName: String,
)

data class Mount(val path: String, val type: String, val description: String, val kvVersion: Int) {
    val browsable get() = kvVersion > 0
}

data class TokenInfo(
    val accessor: String, val displayName: String, val policies: List<String>,
    val path: String, val created: Long, val expire: String?, val ttl: Long,
    val meta: Map<String, String>, val entityId: String, val numUses: Int, val isSelf: Boolean,
)

data class NamedItem(val path: String, val type: String, val description: String)

class BaoApi(baseUrl: String, private val token: String?) {
    private val base = baseUrl.trim().trimEnd('/').toHttpUrl()
    val uiSealUrl = base.newBuilder().addPathSegments("ui/vault/settings/seal").build().toString()

    private suspend fun req(
        method: String, path: String, body: JSONObject? = null,
        list: Boolean = false, auth: Boolean = true,
    ): JSONObject = withContext(Dispatchers.IO) {
        val url = base.newBuilder().addPathSegment("v1").addPathSegments(path.trim('/'))
            .apply { if (list) addQueryParameter("list", "true") }.build()
        val rb = Request.Builder().url(url)
        if (auth && token != null) rb.header("X-Vault-Token", token)
        val payload = when {
            body != null -> body.toString().toRequestBody(JSON_T)
            method == "POST" || method == "PUT" -> "{}".toRequestBody(JSON_T)
            else -> null
        }
        rb.method(method, payload)
        client.newCall(rb.build()).execute().use { r ->
            val txt = r.body?.string().orEmpty()
            if (!r.isSuccessful) {
                val msg = runCatching {
                    val errs = JSONObject(txt).optJSONArray("errors")
                    (0 until (errs?.length() ?: 0)).joinToString("; ") { errs!!.getString(it) }
                }.getOrNull()?.takeIf { it.isNotBlank() }
                throw BaoException(r.code, msg ?: "HTTP ${r.code}")
            }
            if (txt.isBlank()) JSONObject() else JSONObject(txt)
        }
    }

    // ---- seal ----
    suspend fun sealStatus(): SealStatus {
        val o = req("GET", "sys/seal-status", auth = false)
        return SealStatus(
            o.optBoolean("initialized"), o.optBoolean("sealed"), o.optInt("t"), o.optInt("n"),
            o.optInt("progress"), o.optString("version"), o.optString("cluster_name"),
        )
    }

    suspend fun seal() { req("PUT", "sys/seal") }

    suspend fun unseal(key: String): SealStatus {
        val o = req("PUT", "sys/unseal", JSONObject().put("key", key.trim()), auth = false)
        return SealStatus(
            o.optBoolean("initialized", true), o.optBoolean("sealed"), o.optInt("t"), o.optInt("n"),
            o.optInt("progress"), o.optString("version"), o.optString("cluster_name"),
        )
    }

    suspend fun unsealReset() { runCatching { req("PUT", "sys/unseal", JSONObject().put("reset", true), auth = false) } }

    /** Feeds keys one by one until OpenBao reports unsealed. */
    suspend fun unsealAll(keys: List<String>): SealStatus {
        var st = sealStatus()
        for (k in keys.filter { it.isNotBlank() }) {
            if (!st.sealed) break
            st = unseal(k)
        }
        if (st.sealed) unsealReset()
        return st
    }

    // ---- token ----
    suspend fun lookupSelf(): JSONObject = req("GET", "auth/token/lookup-self").getJSONObject("data")

    // ---- mounts / secrets ----
    suspend fun mounts(): List<Mount> {
        val o = req("GET", "sys/mounts")
        val d = o.optJSONObject("data") ?: o
        return d.keys().asSequence().mapNotNull { k ->
            val m = d.optJSONObject(k) ?: return@mapNotNull null
            val type = m.optString("type").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            if (type == "system" || type == "identity") return@mapNotNull null
            val ver = when (type) {
                "kv" -> if (m.optJSONObject("options")?.optString("version") == "2") 2 else 1
                "kv-v2" -> 2
                "kv-v1", "cubbyhole" -> 1
                else -> 0
            }
            Mount(k.trimEnd('/'), type, m.optString("description"), ver)
        }.sortedBy { it.path }.toList()
    }

    /** Lists keys at a folder ("" = mount root). Folders end with '/'. */
    suspend fun list(mount: Mount, folder: String): List<String> = try {
        val p = if (mount.kvVersion == 2) "${mount.path}/metadata/$folder" else "${mount.path}/$folder"
        req("GET", p, list = true).optJSONObject("data")?.optJSONArray("keys").strings().sortedWith(
            compareBy<String>({ !it.endsWith("/") }, { it.lowercase() })
        )
    } catch (e: BaoException) {
        if (e.code == 404) emptyList() else throw e
    }

    /** Returns key/value pairs of a secret, plus the version number for KV v2. */
    suspend fun read(mount: Mount, key: String): Pair<List<Pair<String, String>>, Int?> {
        return if (mount.kvVersion == 2) {
            val d = req("GET", "${mount.path}/data/$key").getJSONObject("data")
            val data = d.optJSONObject("data") ?: JSONObject()
            data.pairs() to d.optJSONObject("metadata")?.optInt("version")
        } else {
            req("GET", "${mount.path}/$key").getJSONObject("data").pairs() to null
        }
    }

    // ---- who has access ----
    suspend fun authMethods(): List<NamedItem> = namedMap(req("GET", "sys/auth"))

    suspend fun auditDevices(): List<NamedItem> = namedMap(req("GET", "sys/audit"))

    suspend fun tokens(limit: Int = 100): List<TokenInfo> {
        val self = runCatching { lookupSelf().optString("accessor") }.getOrDefault("")
        val accessors = req("GET", "auth/token/accessors", list = true)
            .optJSONObject("data")?.optJSONArray("keys").strings()
        return accessors.take(limit).mapNotNull { a ->
            runCatching {
                val d = req("POST", "auth/token/lookup-accessor", JSONObject().put("accessor", a))
                    .getJSONObject("data")
                val meta = d.optJSONObject("meta")
                TokenInfo(
                    accessor = a,
                    displayName = d.optString("display_name"),
                    policies = d.optJSONArray("policies").strings(),
                    path = d.optString("path"),
                    created = d.optLong("creation_time"),
                    expire = d.optString("expire_time").takeIf { it.isNotEmpty() && it != "null" },
                    ttl = d.optLong("ttl"),
                    meta = meta?.keys()?.asSequence()?.associateWith { meta.optString(it) } ?: emptyMap(),
                    entityId = d.optString("entity_id"),
                    numUses = d.optInt("num_uses"),
                    isSelf = a == self,
                )
            }.getOrNull()
        }.sortedByDescending { it.created }
    }

    suspend fun revokeAccessor(accessor: String) {
        req("POST", "auth/token/revoke-accessor", JSONObject().put("accessor", accessor))
    }

    private fun namedMap(o: JSONObject): List<NamedItem> {
        val d = o.optJSONObject("data") ?: o
        return d.keys().asSequence().mapNotNull { k ->
            val m = d.optJSONObject(k) ?: return@mapNotNull null
            if (!m.has("type")) return@mapNotNull null
            NamedItem(k, m.optString("type"), m.optString("description"))
        }.sortedBy { it.path }.toList()
    }

    companion object {
        private val JSON_T = "application/json; charset=utf-8".toMediaType()
        private val client = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}

private fun JSONArray?.strings(): List<String> =
    if (this == null) emptyList() else List(length()) { getString(it) }

private fun JSONObject.pairs(): List<Pair<String, String>> =
    keys().asSequence().map { it to (opt(it)?.toString() ?: "") }.sortedBy { it.first }.toList()
