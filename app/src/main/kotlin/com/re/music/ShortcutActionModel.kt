package com.re.music

/**
 * 桌面长按快捷方式（App Shortcuts）动作定义与纯路由判断，不依赖 Android 类便于单测。
 */
object ShortcutActionModel {

    const val ACTION_SEARCH_ALL = "com.re.music.action.SHORTCUT_SEARCH_ALL"
    const val ACTION_SHUFFLE_PLAY = "com.re.music.action.SHORTCUT_SHUFFLE_PLAY"

    enum class Action { ALL_MUSIC_SEARCH, SHUFFLE_PLAY }

    fun fromIntentAction(intentAction: String?): Action? = when (intentAction) {
        ACTION_SEARCH_ALL -> Action.ALL_MUSIC_SEARCH
        ACTION_SHUFFLE_PLAY -> Action.SHUFFLE_PLAY
        else -> null
    }

    /** 已在搜索页时不再重复压栈，只切回本地全部音乐搜索并聚焦键盘。 */
    fun shouldOpenSearchPage(currentIsSearchPage: Boolean): Boolean = !currentIsSearchPage

    /** 已在播放页时直接换曲目而不重复压栈。 */
    fun shouldOpenPlayerPage(currentIsPlayerPage: Boolean): Boolean = !currentIsPlayerPage
}
