package com.bakeitoff.data.notion

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Headers
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface NotionApiService {

    @Headers(
        "Content-Type: application/json",
        "Notion-Version: 2022-06-28" // Current required API version
    )
    @POST("v1/pages")
    suspend fun addRecipe(
        @Header("Authorization") bearerToken: String,
        @Body request: NotionCreatePageRequest
    ): Response<CreatedPageResponse> // We need the id of the created page

    @Headers(
        "Notion-Version: 2022-06-28",
        "Content-Type: application/json"
    )
    @POST("v1/databases/{database_id}/query")
    suspend fun queryDatabase(
        @Header("Authorization") token: String,
        @Path("database_id") databaseId: String,
        @Body request: QueryDatabaseRequest = QueryDatabaseRequest()
    ): Response<NotionQueryResponse>


    @Headers(
        "Content-Type: application/json"
    )
    @PATCH("v1/pages/{pageId}")
    suspend fun updatePageProperties(
        @Header("Authorization") token: String,
        @Header("Notion-Version") version: String,
        @Path("pageId") pageId: String,
        @Body request: UpdatePageRequest
    ): retrofit2.Response<okhttp3.ResponseBody>

    @PATCH("v1/pages/{page_id}")
    suspend fun updateFullPage(
        @Header("Authorization") token: String,
        @Header("Notion-Version") version: String,
        @Path("page_id") pageId: String,
        @Body request: UpdateFullPageRequest
    ): Response<okhttp3.ResponseBody>

    @PATCH("v1/pages/{page_id}")
    suspend fun archivePage(
        @Header("Authorization") token: String,
        @Header("Notion-Version") version: String,
        @Path("page_id") pageId: String,
        @Body request: ArchivePageRequest
    ): Response<okhttp3.ResponseBody>

    // Page body = the page's child blocks. Used to rewrite the body when a recipe is edited.
    @GET("v1/blocks/{block_id}/children")
    suspend fun getBlockChildren(
        @Header("Authorization") token: String,
        @Header("Notion-Version") version: String,
        @Path("block_id") blockId: String,
        @Query("start_cursor") startCursor: String? = null,
        @Query("page_size") pageSize: Int = 100
    ): Response<BlockChildrenResponse>

    @PATCH("v1/blocks/{block_id}/children")
    suspend fun appendBlockChildren(
        @Header("Authorization") token: String,
        @Header("Notion-Version") version: String,
        @Path("block_id") blockId: String,
        @Body request: AppendBlockChildrenRequest
    ): Response<okhttp3.ResponseBody>

    // Adds columns to the recipes database (used once, for the "cooked" history columns).
    @PATCH("v1/databases/{database_id}")
    suspend fun updateDatabase(
        @Header("Authorization") token: String,
        @Header("Notion-Version") version: String,
        @Path("database_id") databaseId: String,
        @Body request: Map<String, @JvmSuppressWildcards Any>
    ): Response<okhttp3.ResponseBody>

    @DELETE("v1/blocks/{block_id}")
    suspend fun deleteBlock(
        @Header("Authorization") token: String,
        @Header("Notion-Version") version: String,
        @Path("block_id") blockId: String
    ): Response<okhttp3.ResponseBody>
}
