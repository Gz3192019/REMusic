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

    enum class Target { ALL_MUSIC, SEARCH, PLAYER_CURRENT, PLAYER_LIBRARY }

    /**
     * 清栈直达目标解析（v1.0.122 小尾巴拍板：冷启动/热启动均清空 pushStack 直达目标页，
     * 不再叠在旧二级页上，返回时不回旧二级页而退回主外壳曲库 tab）。
     */
    fun resolveTarget(action: Action, hasCurrentTrack: Boolean): Target = when (action) {
        Action.ALL_MUSIC -> Target.ALL_MUSIC
        Action.SEARCH -> Target.SEARCH
        Action.PLAY -> if (hasCurrentTrack) Target.PLAYER_CURRENT else Target.PLAYER_LIBRARY
    }
}
