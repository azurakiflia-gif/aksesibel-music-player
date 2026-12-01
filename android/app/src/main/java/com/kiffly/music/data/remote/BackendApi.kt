package com.kiffly.music.data.remote

import com.kiffly.music.data.remote.dto.CancelResponseDto
import com.kiffly.music.data.remote.dto.DownloadRequestDto
import com.kiffly.music.data.remote.dto.DownloadResponseDto
import com.kiffly.music.data.remote.dto.HealthResponseDto
import com.kiffly.music.data.remote.dto.SearchResponseDto
import com.kiffly.music.data.remote.dto.StreamInfoResponseDto
import com.kiffly.music.data.remote.dto.TaskListResponseDto
import com.kiffly.music.data.remote.dto.TaskStatusResponseDto
import com.kiffly.music.data.remote.dto.VideoInfoResponseDto
import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming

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
}
