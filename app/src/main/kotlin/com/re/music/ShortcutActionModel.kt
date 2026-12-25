package com.re.music

/**
 * 桌面长按快捷方式（App Shortcuts）动作定义与纯路由判断，不依赖 Android 类便于单测。
 */
object ShortcutActionModel {

    const val ACTION_ALL_MUSIC = "com.re.music.action.SHORTCUT_ALL_MUSIC"
    const val ACTION_SEARCH = "com.re.music.action.SHORTCUT_SEARCH"
    const val ACTION_PLAY = "com.re.music.action.SHORTCUT_PLAY"

    enum class Action { ALL_MUSIC, SEARCH, PLAY }

    fun fromIntentAction(intentAction: String?): Action? = when (intentAction) {
        ACTION_ALL_MUSIC -> Action.ALL_MUSIC
        ACTION_SEARCH -> Action.SEARCH
        ACTION_PLAY -> Action.PLAY
        else -> null
    }

    /** 已在全部音乐页时不再重复压栈。 */
    fun shouldOpenAllSongsPage(currentIsAllSongsPage: Boolean): Boolean = !currentIsAllSongsPage

    /** 已在搜索页时不再重复压栈，只聚焦键盘。 */
    fun shouldOpenSearchPage(currentIsSearchPage: Boolean): Boolean = !currentIsSearchPage

    /** 已在播放页时直接更新/继续播放而不重复压栈。 */
    fun shouldOpenPlayerPage(currentIsPlayerPage: Boolean): Boolean = !currentIsPlayerPage
}
