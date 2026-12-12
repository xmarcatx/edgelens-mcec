package it.uniroma1.edgelens.data.remote

import it.uniroma1.edgelens.BuildConfig
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Builds Retrofit clients. Edge and cloud URLs can change at runtime (Settings),
 * so clients are cached per base URL.
 */
class ApiFactory {
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .addInterceptor(HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BASIC else HttpLoggingInterceptor.Level.NONE
        })
        .build()

    private val cache = ConcurrentHashMap<String, Any>()

    @Suppress("UNCHECKED_CAST")
    private fun <T> create(baseUrl: String, service: Class<T>): T =
        cache.getOrPut("${service.name}@$baseUrl") {
            Retrofit.Builder()
                .baseUrl(baseUrl)
                .client(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(service) as Any
        } as T

    fun edge(baseUrl: String): EdgeApi = create(baseUrl, EdgeApi::class.java)
    fun cloud(baseUrl: String): CloudApi = create(baseUrl, CloudApi::class.java)
    val weather: WeatherApi by lazy { create("https://api.open-meteo.com/", WeatherApi::class.java) }

    companion object {
        private val JPEG = "image/jpeg".toMediaType()
        private val JSON = "application/json".toMediaType()

        fun imagePart(file: File): MultipartBody.Part =
            MultipartBody.Part.createFormData("image", file.name, file.asRequestBody(JPEG))

        fun jsonBody(json: String) = json.toRequestBody(JSON)
    }
}
