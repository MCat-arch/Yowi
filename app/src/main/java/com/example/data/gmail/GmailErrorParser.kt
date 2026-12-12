package com.example.data.gmail

import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import retrofit2.HttpException

data class ParsedGoogleApiError(
    val httpCode: Int,
    val reason: String?,
    val status: String?,
    val rawMessage: String?,
    val userFriendlyMessage: String,
    val isOAuthPermissionOrVerificationBlock: Boolean
)

object GmailErrorParser {

    private val moshi: Moshi by lazy { Moshi.Builder().build() }
    private val mapAdapter by lazy {
        val type = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
        moshi.adapter<Map<String, Any?>>(type)
    }

    fun parseHttpException(e: HttpException, accountEmail: String? = null): ParsedGoogleApiError {
        val bodyText = runCatching { e.response()?.errorBody()?.string() }.getOrNull()
        return parseErrorPayload(
            httpCode = e.code(),
            errorBodyJson = bodyText,
            fallbackMessage = e.message(),
            accountEmail = accountEmail
        )
    }

    @Suppress("UNCHECKED_CAST")
    fun parseErrorPayload(
        httpCode: Int,
        errorBodyJson: String?,
        fallbackMessage: String? = null,
        accountEmail: String? = null
    ): ParsedGoogleApiError {
        var reason: String? = null
        var status: String? = null
        var rawMessage: String? = null

        if (!errorBodyJson.isNullOrBlank()) {
            runCatching {
                val root = mapAdapter.fromJson(errorBodyJson)
                val errObj = root?.get("error") as? Map<*, *>
                if (errObj != null) {
                    status = (errObj["status"] as? String)?.takeIf { it.isNotBlank() }
                    rawMessage = (errObj["message"] as? String)?.takeIf { it.isNotBlank() }
                    val errorsArr = errObj["errors"] as? List<*>
                    if (!errorsArr.isNullOrEmpty()) {
                        reason = ((errorsArr.firstOrNull() as? Map<*, *>)?.get("reason") as? String)
                            ?.takeIf { it.isNotBlank() }
                    }
                    if (reason == null) {
                        val detailsArr = errObj["details"] as? List<*>
                        if (!detailsArr.isNullOrEmpty()) {
                            reason = ((detailsArr.firstOrNull() as? Map<*, *>)?.get("reason") as? String)
                                ?.takeIf { it.isNotBlank() }
                        }
                    }
                }
            }
        }

        val acctLabel = accountEmail?.takeIf { it.isNotBlank() } ?: "this account"
        val combinedLower = listOfNotNull(reason, status, rawMessage, fallbackMessage)
            .joinToString(" ")
            .lowercase()

        val friendly = when {
            httpCode == 401 ->
                "Gmail OAuth session expired for $acctLabel. Tap Reconnect or use IMAP App Password."
            httpCode == 403 && reason == "accessNotConfigured" ->
                "Gmail API is disabled on the Google Cloud project (924468562336). Enable Gmail API in Google Cloud Console, or connect $acctLabel via IMAP App Password."
            httpCode == 403 && (
                reason == "insufficientPermissions" ||
                    "insufficient" in combinedLower ||
                    "scope" in combinedLower
                ) ->
                "Google blocked Gmail read access (403) for $acctLabel because the 'Read-only Gmail' permission was not granted or the app is not verified for this account. Reconnect and tick the permission, or connect via IMAP App Password."
            httpCode == 403 ->
                "Google returned HTTP 403 for $acctLabel${rawMessage?.let { ": $it" } ?: ""}. Unverified Gmail OAuth apps only allow the developer & listed OAuth Test Users — to use any email right now, tap 'Add IMAP Email' with a Google App Password."
            else ->
                "Gmail API returned HTTP $httpCode for $acctLabel${rawMessage?.let { ": $it" } ?: "."}"
        }

        return ParsedGoogleApiError(
            httpCode = httpCode,
            reason = reason,
            status = status,
            rawMessage = rawMessage,
            userFriendlyMessage = friendly,
            isOAuthPermissionOrVerificationBlock = httpCode == 401 || httpCode == 403
        )
    }

    fun isAppCheckFailure(t: Throwable): Boolean {
        val msg = generateSequence(t) { it.cause }
            .mapNotNull { it.message }
            .joinToString(" ")
            .lowercase()
        return "app check" in msg ||
            "appcheck" in msg ||
            ("403" in msg && "firebase" in msg)
    }
}
