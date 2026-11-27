package com.example.share

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.data.database.entities.VideoEntity
import java.io.File
import java.util.ArrayList

object SystemShareHelper {

    fun shareSingleVideo(context: Context, video: VideoEntity) {
        try {
            val contentUri = getShareableUri(context, video)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = video.mimeType.ifBlank { "video/*" }
                putExtra(Intent.EXTRA_STREAM, contentUri)
                putExtra(Intent.EXTRA_SUBJECT, video.title)
                putExtra(Intent.EXTRA_TEXT, "${video.title}\nShared via To Watch: Video Player")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Share \"${video.title}\" via").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(context, "Failed to share video: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareMultipleVideos(context: Context, videos: List<VideoEntity>) {
        if (videos.isEmpty()) return
        if (videos.size == 1) {
            shareSingleVideo(context, videos.first())
            return
        }

        try {
            val uris = ArrayList<Uri>()
            videos.forEach { video ->
                val uri = getShareableUri(context, video)
                uris.add(uri)
            }

            val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "video/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                putExtra(Intent.EXTRA_SUBJECT, "${videos.size} Videos")
                putExtra(Intent.EXTRA_TEXT, "Shared ${videos.size} videos via To Watch: Video Player")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Share ${videos.size} videos via").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(context, "Failed to share videos: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun getShareableUri(context: Context, video: VideoEntity): Uri {
        val rawUri = Uri.parse(video.uri)
        if (rawUri.scheme == "content") {
            return rawUri
        }
        val file = File(video.folderPath, video.filename)
        return if (file.exists()) {
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
        } else {
            rawUri
        }
    }
}
