package moe.ouom.neriplayer.data.model.settings.playback

enum class FavoriteTarget {
    LOCAL,
    NETEASE,
    BOTH;

    companion object {
        fun fromStorage(value: String?): FavoriteTarget =
            if (value == null) BOTH else entries.firstOrNull { it.name == value } ?: LOCAL
    }
}
