package com.bakeitoff.data.notion

import com.google.gson.TypeAdapter
import com.google.gson.annotations.JsonAdapter
import com.google.gson.annotations.SerializedName
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonWriter

// Main payload we send to the API
data class NotionCreatePageRequest(
    val parent: NotionDatabaseParent,
    val properties: RecipeProperties,
    val children: List<NotionBlock>
)

data class NotionDatabaseParent(
    @SerializedName("database_id") val databaseId: String
)

// Maps exactly to the columns in the user's Notion database
data class RecipeProperties(
    @SerializedName("Nome") val name: NotionTitle,
    @SerializedName("Tempo de Preparo") val prepTime: NotionRichText,
    @SerializedName("Ingredientes") val ingredients: NotionRichText,
    @SerializedName("Preparo") val instructions: NotionRichText,
    @SerializedName("Tags") val tags: NotionMultiSelect,
    @SerializedName("Favorito") val favorite: NotionCheckbox,
    @SerializedName("Status") val status: NotionStatus,
    @SerializedName("Dicas") val tips: NotionRichText,
    @SerializedName("Link") val link: NotionUrl? = null
)

// Verbose structures required by the Notion API
data class NotionTitle(val title: List<TextObject>)
data class NotionRichText(@SerializedName("rich_text") val richText: List<TextObject>)
data class NotionMultiSelect(@SerializedName("multi_select") val multiSelect: List<SelectOption>)

data class TextObject(val text: TextContent)
data class TextContent(val content: String)
data class SelectOption(val name: String)
// A null url means "clear the link". Gson drops nulls by default, which would send `{}` and
// leave the old link in place on Notion, so this adapter always writes `"url": null` explicitly.
@JsonAdapter(NotionUrlAdapter::class)
data class NotionUrl(val url: String?)

class NotionUrlAdapter : TypeAdapter<NotionUrl>() {
    override fun write(out: JsonWriter, value: NotionUrl?) {
        if (value == null) {
            out.nullValue()
            return
        }
        out.beginObject()
        out.name("url")
        val previous = out.serializeNulls
        out.serializeNulls = true
        if (value.url == null) out.nullValue() else out.value(value.url)
        out.serializeNulls = previous
        out.endObject()
    }

    override fun read(reader: JsonReader): NotionUrl {
        var url: String? = null
        reader.beginObject()
        while (reader.hasNext()) {
            if (reader.nextName() == "url" && reader.peek() != com.google.gson.stream.JsonToken.NULL) {
                url = reader.nextString()
            } else {
                reader.skipValue()
            }
        }
        reader.endObject()
        return NotionUrl(url)
    }
}
data class NotionCheckbox(val checkbox: Boolean)
data class StatusOption(val name: String)
data class NotionStatus(val status: StatusOption)

data class ArchivePageRequest(
    val archived: Boolean = true
)

data class UpdateFullPageRequest(
    val properties: RecipeProperties
)

data class AppendBlockChildrenRequest(val children: List<NotionBlock>)

data class BlockChildrenResponse(
    val results: List<BlockRef>,
    @SerializedName("has_more") val hasMore: Boolean = false,
    @SerializedName("next_cursor") val nextCursor: String? = null
)

data class BlockRef(val id: String)

open class NotionBlock(
    val `object`: String = "block",
    val type: String
)

class Heading2Block(
    @SerializedName("heading_2") val heading2: NotionRichText
) : NotionBlock(type = "heading_2")

class Heading3Block(
    @SerializedName("heading_3") val heading3: NotionRichText
) : NotionBlock(type = "heading_3")

class BulletedListBlock(
    @SerializedName("bulleted_list_item") val bulletedListItem: NotionRichText
) : NotionBlock(type = "bulleted_list_item")

class NumberedListBlock(
    @SerializedName("numbered_list_item") val numberedListItem: NotionRichText
) : NotionBlock(type = "numbered_list_item")
