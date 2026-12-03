package com.kiffly.music.data.remote

import com.kiffly.music.data.remote.dto.CancelResponseDto
import com.kiffly.music.data.remote.dto.DownloadRequestDto
import com.kiffly.music.data.remote.dto.DownloadResponseDto
import com.kiffly.music.data.remote.dto.HealthResponseDto
import com.kiffly.music.data.remote.dto.SearchResponseDto
import com.kiffly.music.data.remote.dto.SeparationEnginesResponseDto
import com.kiffly.music.data.remote.dto.SeparationStartResponseDto
import com.kiffly.music.data.remote.dto.SeparationStatusResponseDto
import com.kiffly.music.data.remote.dto.StreamInfoResponseDto
import com.kiffly.music.data.remote.dto.TaskListResponseDto
import com.kiffly.music.data.remote.dto.TaskStatusResponseDto
import com.kiffly.music.data.remote.dto.VideoInfoResponseDto
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming
import retrofit2.http.Url

interface BackendApi {

    @GET("health")
    suspend fun checkHealth(): HealthResponseDto

    @GET("api/search")
    suspend fun searchTracks(
        @Query("q") query: String,
        @Query("max_results") maxResults: Int = 25
    ): SearchResponseDto

    @GET("api/recommendations")
    suspend fun getRecommendations(): SearchResponseDto

    @GET("api/info/{videoId}")
    suspend fun getVideoInfo(
        @Path("videoId") videoId: String
    ): VideoInfoResponseDto

    @GET("api/stream/{videoId}")
    suspend fun getStreamInfo(
        @Path("videoId") videoId: String
    ): StreamInfoResponseDto

    @POST("api/download")
    suspend fun requestDownload(
        @Body request: DownloadRequestDto
    ): DownloadResponseDto

    @GET("api/tasks")
    suspend fun listTasks(): TaskListResponseDto

    @GET("api/tasks/{taskId}")
    suspend fun getTaskStatus(
        @Path("taskId") taskId: String
    ): TaskStatusResponseDto

    @POST("api/tasks/{taskId}/cancel")
    suspend fun cancelTask(
        @Path("taskId") taskId: String
    ): CancelResponseDto

    @Streaming
    @GET("api/files/{filename}")
    suspend fun downloadFile(
        @Path("filename") filename: String
    ): ResponseBody

    @GET("api/separate/engines")
    suspend fun getSeparationEngines(): SeparationEnginesResponseDto

    @Multipart
    @POST("api/separate")
    suspend fun startSeparation(
        @Part file: MultipartBody.Part?,
        @Part("videoId") videoId: RequestBody,
        @Part("engine") engine: RequestBody,
        @Part("mode") mode: RequestBody,
        @Part("title") title: RequestBody
    ): SeparationStartResponseDto

    @GET("api/separate/status/{jobId}")
    suspend fun getSeparationStatus(
        @Path("jobId") jobId: String
    ): SeparationStatusResponseDto

    @Streaming
    @GET
    suspend fun downloadFromUrl(
        @Url fullOrRelativeUrl: String
    ): ResponseBody
}
