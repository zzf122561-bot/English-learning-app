package com.xuesui.englishapp.media

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.FileDataSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import java.io.IOException

/** Media3 invokes open on its loader thread, including prebuffer, replay and random seeks. */
@androidx.annotation.OptIn(UnstableApi::class)
internal fun AudioLease.mediaSource(index: Int, item: MediaItem): ProgressiveMediaSource {
    val factory = DataSource.Factory {
        val source = FileDataSource()
        object : DataSource by source {
            override fun open(dataSpec: DataSpec): Long {
                try {
                    return openVerified(index) { file ->
                        require(dataSpec.uri == Uri.fromFile(file))
                        source.open(dataSpec)
                    }
                } catch (failure: Exception) {
                    throw IOException("第${index + 1}段音频不可用，请重新导入学习包", failure)
                }
            }
        }
    }
    return ProgressiveMediaSource.Factory(factory)
        .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(0))
        .createMediaSource(item)
}
