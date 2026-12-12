package com.example.data.gmail

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path
import retrofit2.http.Query
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class GmailProfileResponse(
    @Json(name = "emailAddress") val emailAddress: String = "",
    @Json(name = "messagesTotal") val messagesTotal: Long = 0L,
    @Json(name = "historyId") val historyId: String? = null
)

@JsonClass(generateAdapter = true)
data class GmailMessageListResponse(
    @Json(name = "messages") val messages: List<GmailMessageStub>? = null,
    @Json(name = "nextPageToken") val nextPageToken: String? = null,
    @Json(name = "resultSizeEstimate") val resultSizeEstimate: Long? = null
)

@JsonClass(generateAdapter = true)
data class GmailMessageStub(
    @Json(name = "id") val id: String,
    @Json(name = "threadId") val threadId: String
)

@JsonClass(generateAdapter = true)
data class GmailMessageResponse(
    @Json(name = "id") val id: String,
    @Json(name = "threadId") val threadId: String,
    @Json(name = "labelIds") val labelIds: List<String>? = null,
    @Json(name = "snippet") val snippet: String? = null,
    @Json(name = "historyId") val historyId: String? = null,
    @Json(name = "internalDate") val internalDate: String? = null,
    @Json(name = "payload") val payload: GmailMessagePart? = null
)

@JsonClass(generateAdapter = true)
data class GmailMessagePart(
    @Json(name = "partId") val partId: String? = null,
    @Json(name = "mimeType") val mimeType: String? = null,
    @Json(name = "filename") val filename: String? = null,
    @Json(name = "headers") val headers: List<GmailHeader>? = null,
    @Json(name = "body") val body: GmailBody? = null,
    @Json(name = "parts") val parts: List<GmailMessagePart>? = null
)

@JsonClass(generateAdapter = true)
data class GmailHeader(
    @Json(name = "name") val name: String,
    @Json(name = "value") val value: String
)

@JsonClass(generateAdapter = true)
data class GmailBody(
    @Json(name = "size") val size: Int = 0,
    @Json(name = "data") val data: String? = null
)

interface GmailRestApi {
    @GET("gmail/v1/users/me/profile")
    suspend fun getProfile(
        @Header("Authorization") bearerToken: String
    ): GmailProfileResponse

    @GET("gmail/v1/users/me/messages")
    suspend fun listMessages(
        @Header("Authorization") bearerToken: String,
        @Query("q") query: String,
        @Query("pageToken") pageToken: String? = null,
        @Query("maxResults") maxResults: Int = 100,
        @Query("includeSpamTrash") includeSpamTrash: Boolean = false
    ): GmailMessageListResponse

    @GET("gmail/v1/users/me/messages/{id}")
    suspend fun getMessage(
        @Header("Authorization") bearerToken: String,
        @Path("id") messageId: String,
        @Query("format") format: String = "full"
    ): GmailMessageResponse
}

data class ScanPeriodWindow(
    val gmailQuery: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val startIso: String,
    val endIso: String,
    val timezoneId: String
)

object GmailApiClient {
    private const val BASE_URL = "https://gmail.googleapis.com/"

    private val moshi: Moshi by lazy {
        Moshi.Builder()
            .add(KotlinJsonAdapterFactory())
            .build()
    }

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    val api: GmailRestApi by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(GmailRestApi::class.java)
    }

    fun buildPeriodWindow(
        startDateIso: String,
        endDateIso: String,
        timezoneId: String
    ): ScanPeriodWindow {
        val tz = TimeZone.getTimeZone(timezoneId.ifBlank { "UTC" })
        val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = tz
            isLenient = false
        }
        val parsedStart = runCatching { parser.parse(startDateIso) }.getOrNull()
        val parsedEnd = runCatching { parser.parse(endDateIso) }.getOrNull()

        val startCal = Calendar.getInstance(tz).apply {
            if (parsedStart != null) time = parsedStart else add(Calendar.DAY_OF_YEAR, -7)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val endCal = Calendar.getInstance(tz).apply {
            if (parsedEnd != null) time = parsedEnd
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }

        val startMs = minOf(startCal.timeInMillis, endCal.timeInMillis)
        val endMs = maxOf(startCal.timeInMillis, endCal.timeInMillis)
        // Gmail search operators after/before have coarse date boundaries; use +/- 1 day pad
        // and enforce exact startMs..endMs client-side against internalDate in user timezone.
        val queryAfterSec = (startMs / 1000L) - 86_400L
        val queryBeforeSec = (endMs / 1000L) + 86_400L
        val query = "after:$queryAfterSec before:$queryBeforeSec -in:spam -in:trash"

        val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).apply {
            timeZone = tz
        }
        return ScanPeriodWindow(
            gmailQuery = query,
            startEpochMs = startMs,
            endEpochMs = endMs,
            startIso = isoFmt.format(startMs),
            endIso = isoFmt.format(endMs),
            timezoneId = tz.id
        )
    }
}
