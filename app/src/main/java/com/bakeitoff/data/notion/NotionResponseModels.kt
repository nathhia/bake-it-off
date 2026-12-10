package com.bakeitoff.data.notion

import com.google.gson.annotations.SerializedName

data class QueryDatabaseRequest(
    val start_cursor: String? = null
)

// Main search response (paginated)
data class NotionQueryResponse(
    val results: List<NotionPageResponse>,
    val next_cursor: String? = null,
    val has_more: Boolean = false
)

// Each page (recipe) in the list
data class NotionPageResponse(
    val id: String,
    val properties: NotionPageProperties
)

// Response from creating a page (POST /v1/pages) — we only need the new id,
// so we can insert the recipe into the local list without a new fetch.
data class CreatedPageResponse(
    val id: String
)

// The table columns (use the exact names of your Notion columns)
data class NotionPageProperties(
    @SerializedName("Nome") val name: NotionPropertyTitle?,
    @SerializedName("Tempo de Preparo") val prepTime: NotionPropertyRichText?,
    @SerializedName("Tags") val tags: NotionPropertyMultiSelect?,

    @SerializedName("Ingredientes") val ingredients: NotionPropertyRichText?,
    @SerializedName("Preparo") val instructions: NotionPropertyRichText?,
    @SerializedName("Favorito") val favorite: NotionPropertyCheckbox? = null,
    @SerializedName("Status") val status: StatusProperty? = null,
    @SerializedName("Link") val link: UrlProperty? = null,
    @SerializedName("Dicas") val tips: NotionPropertyRichText?,
    @SerializedName(NotionColumns.LAST_COOKED) val lastCooked: DateProperty? = null,
    @SerializedName(NotionColumns.TIMES_COOKED) val timesCooked: NumberProperty? = null,
)

object NotionColumns {
    const val LAST_COOKED = "Última vez que fiz"
    const val TIMES_COOKED = "Vezes que fiz"
}

data class DateProperty(val date: DateValue? = null)
data class DateValue(val start: String? = null)
data class NumberProperty(val number: Double? = null)

// Internal structures for reading the text that comes back from Notion
data class NotionPropertyTitle(val title: List<TextObject>)
data class NotionPropertyRichText(val rich_text: List<TextObject>)
data class NotionPropertyMultiSelect(val multi_select: List<SelectOption>)

data class UrlProperty(
    @SerializedName("url")
    val url: String? = null
)

data class NotionPropertyCheckbox(
    @SerializedName("checkbox") val checkbox: Boolean
)
data class UpdatePageRequest(val properties: UpdateProperties)

data class UpdateProperties(
    @SerializedName("Favorito") val favorite: CheckboxProperty? = null,
    @SerializedName("Status") val status: StatusProperty? = null,
    @SerializedName(NotionColumns.LAST_COOKED) val lastCooked: DateWrite? = null,
    @SerializedName(NotionColumns.TIMES_COOKED) val timesCooked: NumberWrite? = null
)

data class NumberWrite(val number: Int)

// A null date means "clear it" (undoing the first mark). Gson drops nulls, which would send
// `{}` and change nothing, so — as with NotionUrl — this always writes `"date": null` explicitly.
@com.google.gson.annotations.JsonAdapter(DateWriteAdapter::class)
data class DateWrite(val start: String?)

class DateWriteAdapter : com.google.gson.TypeAdapter<DateWrite>() {
    override fun write(out: com.google.gson.stream.JsonWriter, value: DateWrite?) {
        if (value == null) {
            out.nullValue()
            return
        }
        out.beginObject()
        out.name("date")
        if (value.start == null) {
            val previous = out.serializeNulls
            out.serializeNulls = true
            out.nullValue()
            out.serializeNulls = previous
        } else {
            out.beginObject().name("start").value(value.start).endObject()
        }
        out.endObject()
    }

    override fun read(reader: com.google.gson.stream.JsonReader): DateWrite {
        reader.skipValue()
        return DateWrite(null)
    }
}

data class StatusProperty(val status: StatusName)
data class StatusName(val name: String)
data class CheckboxProperty(val checkbox: Boolean)