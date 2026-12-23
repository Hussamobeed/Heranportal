package com.saba.portal.network

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class SabaApiException(message: String, val statusCode: Int = 400) : Exception(message)

/**
 * HTTPS client for SABA Edge Function portal endpoints (/functions/v1/api/portal/...).
 */
class SabaPortalClient {

    companion object {
        const val DEFAULT_API_ENDPOINT = "https://jvexyrhpqofmqqisigpr.supabase.co/functions/v1/api"
    }

    fun normalizeBaseEndpoint(rawEndpoint: String): String {
        val cleaned = rawEndpoint.trim().trimEnd('/')
        val url = runCatching { URL(cleaned) }.getOrNull()
            ?: throw SabaApiException("رابط خادم SABA غير صالح")
        if (url.protocol != "https") {
            throw SabaApiException("يجب أن يستخدم خادم SABA بروتوكول HTTPS")
        }
        val path = url.path.trimEnd('/')
        return when {
            path.endsWith("/functions/v1/api/portal") -> cleaned
            path.endsWith("/functions/v1/api") -> "$cleaned/portal"
            path.isEmpty() -> "$cleaned/functions/v1/api/portal"
            else -> "$cleaned/portal"
        }
    }

    fun distributorLogin(
        baseEndpoint: String,
        installationId: String,
        accountCode: String,
        password: String
    ): JSONObject = post(
        url = "${normalizeBaseEndpoint(baseEndpoint)}/distributor/login",
        body = JSONObject()
            .put("installationId", installationId)
            .put("accountCode", accountCode.trim())
            .put("password", password),
        token = null
    )

    fun distributorPair(
        baseEndpoint: String,
        installationId: String,
        pairingCode: String
    ): JSONObject = post(
        url = "${normalizeBaseEndpoint(baseEndpoint)}/distributor/pair",
        body = JSONObject()
            .put("installationId", installationId)
            .put("code", pairingCode.trim()),
        token = null
    )

    fun distributorSnapshot(
        baseEndpoint: String,
        installationId: String,
        token: String
    ): JSONObject = post(
        url = "${normalizeBaseEndpoint(baseEndpoint)}/distributor/snapshot",
        body = JSONObject().put("installationId", installationId),
        token = token
    )

    fun distributorSync(
        baseEndpoint: String,
        installationId: String,
        token: String,
        operations: JSONArray
    ): JSONObject = post(
        url = "${normalizeBaseEndpoint(baseEndpoint)}/distributor/sync",
        body = JSONObject()
            .put("installationId", installationId)
            .put("operations", operations),
        token = token
    )

    fun distributorCardInspect(
        baseEndpoint: String,
        installationId: String,
        token: String,
        query: String,
        routerId: String? = null
    ): JSONObject = post(
        url = "${normalizeBaseEndpoint(baseEndpoint)}/distributor/card-inspect",
        body = JSONObject()
            .put("installationId", installationId)
            .put("query", query.trim())
            .apply { if (!routerId.isNullOrBlank()) put("routerId", routerId) },
        token = token
    )

    fun groceryClaim(
        baseEndpoint: String,
        installationId: String,
        invitationCode: String,
        password: String
    ): JSONObject = post(
        url = "${normalizeBaseEndpoint(baseEndpoint)}/grocery/claim",
        body = JSONObject()
            .put("installationId", installationId)
            .put("code", invitationCode.trim())
            .put("password", password),
        token = null
    )

    fun groceryLogin(
        baseEndpoint: String,
        installationId: String,
        accountCode: String,
        password: String
    ): JSONObject = post(
        url = "${normalizeBaseEndpoint(baseEndpoint)}/grocery/login",
        body = JSONObject()
            .put("installationId", installationId)
            .put("accountCode", accountCode.trim())
            .put("password", password),
        token = null
    )

    fun grocerySnapshot(
        baseEndpoint: String,
        installationId: String,
        token: String
    ): JSONObject = post(
        url = "${normalizeBaseEndpoint(baseEndpoint)}/grocery/snapshot",
        body = JSONObject().put("installationId", installationId),
        token = token
    )

    fun groceryOrder(
        baseEndpoint: String,
        installationId: String,
        token: String,
        operationId: String,
        items: JSONArray,
        note: String
    ): JSONObject = post(
        url = "${normalizeBaseEndpoint(baseEndpoint)}/grocery/order",
        body = JSONObject()
            .put("installationId", installationId)
            .put("operationId", operationId)
            .put("items", items)
            .put("note", note),
        token = token
    )

    fun groceryMarkSold(
        baseEndpoint: String,
        installationId: String,
        token: String,
        operationId: String,
        voucherIds: JSONArray
    ): JSONObject = post(
        url = "${normalizeBaseEndpoint(baseEndpoint)}/grocery/sale",
        body = JSONObject()
            .put("installationId", installationId)
            .put("operationId", operationId)
            .put("voucherIds", voucherIds),
        token = token
    )

    private fun post(url: String, body: JSONObject, token: String?): JSONObject {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            instanceFollowRedirects = false
            connectTimeout = 15_000
            readTimeout = 45_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (!token.isNullOrBlank()) {
                setRequestProperty("X-Saba-Portal-Token", token)
            }
        }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val parsed = runCatching { JSONObject(text) }.getOrNull()
                ?: throw SabaApiException("تعذر قراءة استجابة خادم SABA ($code)", code)
            if (code !in 200..299 || !parsed.has("data")) {
                throw SabaApiException(parsed.optString("error", "تعذر الاتصال بخادم SABA"), code)
            }
            return parsed.getJSONObject("data")
        } finally {
            conn.disconnect()
        }
    }
}
