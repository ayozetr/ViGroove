package app.vigroove.core.database

import androidx.room.TypeConverter
import io.ktor.http.Url

object Converters {
    @TypeConverter
    fun urlToString(url: Url) = url.toString()

    @TypeConverter
    fun stringToUrl(string: String) = Url(string)
}
