package com.offline.maxplayer

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

data class VideoItem(val title: String, val uri: Uri, val folderName: String, val durationMs: Long)

class MainActivity : AppCompatActivity() {

    private lateinit var listViewVideos: ListView
    private lateinit var tvHeaderTitle: TextView
    private lateinit var btnBackFolder: ImageButton

    private val allVideos = mutableListOf<VideoItem>()
    private val folderMap = linkedMapOf<String, MutableList<VideoItem>>()
    private var currentFolder: String? = null

    private val requestPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) loadDeviceVideos()
            else Toast.makeText(this, "Storage permission needed", Toast.LENGTH_LONG).show()
        }

    private val pickFileLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            uri?.let {
                try {
                    contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (_: Exception) {}
                openPlayer(it, it.lastPathSegment ?: "Local Video")
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        listViewVideos = findViewById(R.id.listViewVideos)
        tvHeaderTitle = findViewById(R.id.tvHeaderTitle)
        btnBackFolder = findViewById(R.id.btnBackFolder)

        findViewById<Button>(R.id.btnPickFile).setOnClickListener {
            pickFileLauncher.launch(arrayOf("video/*", "*/*"))
        }

        btnBackFolder.setOnClickListener {
            showFolders()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (currentFolder != null) {
                    showFolders()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        checkPermissionAndLoad()
    }

    private fun checkPermissionAndLoad() {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

        if (ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED) {
            loadDeviceVideos()
        } else {
            requestPermissionLauncher.launch(permission)
        }
    }

    private fun loadDeviceVideos() {
        allVideos.clear()
        folderMap.clear()

        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Video.Media.DURATION
        )
        val sortOrder = "${MediaStore.Video.Media.DATE_ADDED} DESC"

        contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            projection,
            null,
            null,
            sortOrder
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val bucketCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            val durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val name = cursor.getString(nameCol) ?: "Unknown"
                val folder = cursor.getString(bucketCol) ?: "Internal Storage"
                val duration = cursor.getLong(durCol)
                val contentUri = Uri.withAppendedPath(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id.toString())

                val item = VideoItem(name, contentUri, folder, duration)
                allVideos.add(item)
                folderMap.getOrPut(folder) { mutableListOf() }.add(item)
            }
        }
        showFolders()
    }

    private fun showFolders() {
        currentFolder = null
        tvHeaderTitle.text = "Folders (${folderMap.size})"
        btnBackFolder.visibility = View.GONE

        val folders = folderMap.keys.toList()
        listViewVideos.adapter = object : ArrayAdapter<String>(this, android.R.layout.simple_list_item_2, android.R.id.text1, folders) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getView(position, convertView, parent)
                val folderName = folders[position]
                val count = folderMap[folderName]?.size ?: 0
                view.findViewById<TextView>(android.R.id.text1).apply {
                    text = "📁  $folderName"
                    setTextColor(Color.WHITE)
                    textSize = 17f
                }
                view.findViewById<TextView>(android.R.id.text2).apply {
                    text = "$count videos"
                    setTextColor(Color.LTGRAY)
                }
                return view
            }
        }

        listViewVideos.setOnItemClickListener { _, _, position, _ ->
            showVideosInFolder(folders[position])
        }
    }

    private fun showVideosInFolder(folderName: String) {
        currentFolder = folderName
        val videos = folderMap[folderName] ?: return
        tvHeaderTitle.text = folderName
        btnBackFolder.visibility = View.VISIBLE

        listViewVideos.adapter = object : ArrayAdapter<VideoItem>(this, android.R.layout.simple_list_item_2, android.R.id.text1, videos) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getView(position, convertView, parent)
                val video = videos[position]
                view.findViewById<TextView>(android.R.id.text1).apply {
                    text = video.title
                    setTextColor(Color.WHITE)
                    textSize = 15f
                }
                view.findViewById<TextView>(android.R.id.text2).apply {
                    val mins = (video.durationMs / 1000) / 60
                    val secs = (video.durationMs / 1000) % 60
                    text = String.format("%02d:%02d", mins, secs)
                    setTextColor(Color.GRAY)
                }
                return view
            }
        }

        listViewVideos.setOnItemClickListener { _, _, position, _ ->
            val video = videos[position]
            openPlayer(video.uri, video.title)
        }
    }

    private fun openPlayer(uri: Uri, title: String) {
        val intent = Intent(this, PlayerActivity::class.java).apply {
            data = uri
            putExtra("VIDEO_TITLE", title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(intent)
    }
}
