package com.remusic.remusic

import com.ryanheise.audioservice.AudioServiceActivity

/// 必须继承 AudioServiceActivity：它复用 audio_service 的 FlutterEngine，
/// 通知栏/锁屏点进来不会重建一个播放器实例（否则会出现「两个播放器各自播」）。
class MainActivity : AudioServiceActivity()
