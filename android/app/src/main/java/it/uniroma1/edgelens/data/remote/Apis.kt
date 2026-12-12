package it.uniroma1.edgelens.data.remote

import com.google.gson.annotations.SerializedName
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Query

// ---------------------------------------------------------------- DTOs

data class LabelDto(val label: String, val score: Float)

data class AnalysisResponseDto(
    val width: Int,
    val height: Int,
    val brightness: Double,
    val sharpness: Double,
    @SerializedName("edge_density") val edgeDensity: Double,
    @SerializedName("dominant_color") val dominantColor: String?,
    @SerializedName("face_count") val faceCount: Int,
    val labels: List<LabelDto>?,
    @SerializedName("processing_ms") val processingMs: Double,
    @SerializedName("server_ms") val serverMs: Double?,
    val classifier: String?,
    val tier: String?,
    val instance: String?,
)

data class HealthDto(val status: String, val tier: String?, val classifier: String?, val instance: String?)

data class EdgeSubmitResponseDto(
    val id: String,
    val forwarded: Boolean,
    @SerializedName("cloud_id") val cloudId: String?,
    val error: String?,
    @SerializedName("bytes_in") val bytesIn: Long,
    @SerializedName("bytes_out") val bytesOut: Long,
)

data class CloudSubmitResponseDto(val id: String)

data class OpenMeteoResponse(val current: OpenMeteoCurrent?)
data class OpenMeteoCurrent(
    @SerializedName("temperature_2m") val temperature: Double,
    @SerializedName("wind_speed_10m") val windSpeed: Double,
    @SerializedName("weather_code") val weatherCode: Int,
)

// ---------------------------------------------------------------- APIs

// NB: Retrofit service interfaces cannot extend other interfaces, so /health and
// /analyze (same Python core on edge and cloud) are declared in both.

/** Mobile -> Edge (your PC on the LAN): analysis + store-and-forward upload (3-tier). */
interface EdgeApi {
    @GET("health")
    suspend fun health(): HealthDto

    @Multipart
    @POST("analyze")
    suspend fun analyze(
        @Header("Authorization") authorization: String?,
        @Header("X-User-Id") uid: String?,
        @Part image: MultipartBody.Part,
    ): AnalysisResponseDto

    @Multipart
    @POST("observations")
    suspend fun submit(
        @Header("Authorization") authorization: String?,
        @Header("X-User-Id") uid: String?,
        @Part image: MultipartBody.Part,
        @Part("metadata") metadata: RequestBody,
    ): EdgeSubmitResponseDto
}

/** Mobile -> Cloud through the Load Balancer: /analyze on the VM group, /api on Cloud Run (2-tier). */
interface CloudApi {
    @GET("health")
    suspend fun health(): HealthDto

    @Multipart
    @POST("analyze")
    suspend fun analyze(
        @Header("Authorization") authorization: String?,
        @Header("X-User-Id") uid: String?,
        @Part image: MultipartBody.Part,
    ): AnalysisResponseDto

    @Multipart
    @POST("api/observations")
    suspend fun submit(
        @Header("Authorization") authorization: String?,
        @Header("X-User-Id") uid: String?,
        @Part image: MultipartBody.Part,
        @Part("metadata") metadata: RequestBody,
    ): CloudSubmitResponseDto
}

/** External REST API (no key needed): https://open-meteo.com */
interface WeatherApi {
    @GET("v1/forecast")
    suspend fun current(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("current") fields: String = "temperature_2m,weather_code,wind_speed_10m",
    ): OpenMeteoResponse
}
