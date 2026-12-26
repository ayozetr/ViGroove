package app.vigroove.android.service

import app.vigroove.android.models.Song

internal fun song(id: String) = Song(id = id, title = id, durationText = null, thumbnailUrl = null)
