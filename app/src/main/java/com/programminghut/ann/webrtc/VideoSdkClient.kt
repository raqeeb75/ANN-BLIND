package com.programminghut.ann.webrtc

import android.content.Context
import android.util.Log
import live.videosdk.rtc.android.VideoSDK

class VideoSdkClient(private val context: Context) {
    fun initSdk() {
        VideoSDK.initialize(context)
        Log.d("VideoSdkClient", "VideoSDK initialized")
    }
}
