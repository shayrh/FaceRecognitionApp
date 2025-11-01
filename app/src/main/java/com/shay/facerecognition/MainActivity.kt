package com.shay.facerecognition

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.app.AlertDialog
import android.graphics.Bitmap
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import android.view.Menu
import android.view.MenuItem
import android.content.Intent
import android.widget.TextView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.mlkit.vision.face.Face
import com.shay.facerecognition.data.FaceRepository
import com.shay.facerecognition.ml.EmbeddingMatcher
import com.shay.facerecognition.ml.FaceEmbedder
import com.shay.facerecognition.util.ImageUtils
import com.shay.facerecognition.vision.FaceAnalyzer
import com.shay.facerecognition.vision.OverlayView
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.common.InputImage
import com.shay.facerecognition.util.BiometricAuth

class MainActivity : AppCompatActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var overlayView: OverlayView
    private lateinit var enrollFab: FloatingActionButton
    private lateinit var switchFab: FloatingActionButton
    private lateinit var captureFab: FloatingActionButton
    private lateinit var galleryFab: FloatingActionButton
    private lateinit var topMatchText: TextView

    private lateinit var cameraExecutor: ExecutorService
    private var faceAnalyzer: FaceAnalyzer? = null
    private var imageCapture: ImageCapture? = null
    private var cameraProviderRef: ProcessCameraProvider? = null
    private lateinit var repository: FaceRepository
    private lateinit var matcher: EmbeddingMatcher
    private lateinit var embedder: FaceEmbedder

    @Volatile private var lastLabels: List<String> = emptyList()
    @Volatile private var lastPersonIds: List<Int?> = emptyList()
    @Volatile private var useFrontCamera: Boolean = false
    @Volatile private var locked: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        previewView = findViewById(R.id.previewView)
        overlayView = findViewById(R.id.overlayView)
        topMatchText = findViewById(R.id.textTopMatch)
        enrollFab = findViewById(R.id.fabEnroll)
        switchFab = findViewById(R.id.fabSwitch)
        captureFab = findViewById(R.id.fabCapture)
        galleryFab = findViewById(R.id.fabGallery)

        cameraExecutor = Executors.newSingleThreadExecutor()
        repository = FaceRepository(this)
        matcher = EmbeddingMatcher().also { it.load(repository.loadAllEmbeddings()) }
        embedder = FaceEmbedder(this)
        if (!embedder.isReady()) {
            Toast.makeText(this, "Face model missing. Add mobile_facenet.tflite to assets.", Toast.LENGTH_LONG).show()
        }

        // Optional biometric gate at app launch
        if (repository.isBiometricRequired()) {
            if (com.shay.facerecognition.util.BiometricAuth.isAvailable(this)) {
                com.shay.facerecognition.util.BiometricAuth.authenticate(
                    this,
                    title = getString(R.string.app_name),
                    subtitle = "Authenticate to unlock",
                    onSuccess = { /* proceed */ },
                    onFailOrCancel = { finish() }
                )
            } else {
                Toast.makeText(this, "Biometric not available; enable device lock", Toast.LENGTH_LONG).show()
                finish()
                return
            }
        }

        // Load persisted camera facing preference
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        useFrontCamera = prefs.getBoolean(KEY_FRONT, false)

        enrollFab.setOnClickListener { requestEnrollmentCapture() }
        switchFab.setOnClickListener {
            useFrontCamera = !useFrontCamera
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_FRONT, useFrontCamera).apply()
            startCamera()
        }
        captureFab.setOnClickListener { captureAndSave() }
        galleryFab.setOnClickListener {
            startActivity(Intent(this, com.shay.facerecognition.ui.CapturesActivity::class.java))
        }

        overlayView.setOnLabelTapListener { personId, name ->
            showOverlayActions(personId, name)
        }

        if (hasCameraPermission()) {
            startCamera()
        } else {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.CAMERA),
                REQ_CAMERA
            )
        }
    }

    private fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    @OptIn(ExperimentalGetImage::class)
    private fun startCamera() {
        if (locked) return
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            cameraProviderRef = cameraProvider

            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }

            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()

            imageCapture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .build()

            faceAnalyzer?.close()
            faceAnalyzer = FaceAnalyzer(
                this,
                overlayView,
                onFaces = { faces ->
                    // If we have labels from recognition, overlay them; else blank labels were already set
                    if (lastLabels.isNotEmpty() && faces.isNotEmpty()) {
                        overlayView.updateBoxes(
                            faces.map { android.graphics.RectF(it.boundingBox) },
                            lastLabels,
                            lastPersonIds
                        )
                    }
                },
                onFrameSampled = { bmp, faces, rotation ->
                    performRecognition(bmp, faces, rotation)
                },
                sampleIntervalMs = 600L
            )
            faceAnalyzer?.isFrontCamera = useFrontCamera
            analysis.setAnalyzer(cameraExecutor, faceAnalyzer!!)

            val cameraSelector = if (useFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(this, cameraSelector, preview, analysis, imageCapture)
            } catch (e: Exception) {
                Toast.makeText(this, "Camera bind failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_CAMERA && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            Toast.makeText(this, "Camera permission required", Toast.LENGTH_LONG).show()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        faceAnalyzer?.close()
        cameraExecutor.shutdown()
    }

    override fun onResume() {
        super.onResume()
        // Refresh matcher in case identities changed in background screens
        matcher.load(repository.loadAllEmbeddings())
        if (locked) {
            if (BiometricAuth.isAvailable(this)) {
                BiometricAuth.authenticate(
                    this,
                    title = getString(R.string.app_name),
                    subtitle = "Authenticate to unlock",
                    onSuccess = {
                        locked = false
                        startCamera()
                        runOnUiThread { topMatchText.text = "" }
                    },
                    onFailOrCancel = {
                        // remain locked
                    }
                )
            } else {
                Toast.makeText(this, "Biometric not available", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (repository.isAutoLockEnabled()) {
            locked = true
            cameraProviderRef?.unbindAll()
            topMatchText.text = "Locked"
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_identities -> {
                startActivity(Intent(this, com.shay.facerecognition.ui.IdentitiesActivity::class.java))
                true
            }
            R.id.action_settings -> {
                startActivity(Intent(this, com.shay.facerecognition.ui.SettingsActivity::class.java))
                true
            }
            R.id.action_captures -> {
                startActivity(Intent(this, com.shay.facerecognition.ui.CapturesActivity::class.java))
                true
            }
            R.id.action_lock -> {
                lockApp()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    companion object {
        private const val REQ_CAMERA = 1001
        private const val PREFS = "faceid_local_prefs"
        private const val KEY_FRONT = "use_front_camera"
    }

    // Enrollment flow: capture next frame, embed largest face, prompt for name, save
    private fun requestEnrollmentCapture() {
        Toast.makeText(this, "Capturing face for enroll...", Toast.LENGTH_SHORT).show()
        // Reuse recognition sampler by waiting for next sampled frame and handling just once
        // We’ll process next sampled frame in performRecognition but short-circuit into enrollment
        // by setting a one-shot flag
        pendingEnroll = true
    }

    @Volatile private var pendingEnroll: Boolean = false

    private fun performRecognition(bitmap: Bitmap, faces: List<Face>, rotationDegrees: Int) {
        if (faces.isEmpty()) {
            runOnUiThread { topMatchText.text = "" }
            return
        }
        if (!embedder.isReady()) {
            runOnUiThread { topMatchText.text = "" }
            return
        }

        if (pendingEnroll) {
            pendingEnroll = false
            val face = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() } ?: faces.first()
            val upright = ImageUtils.rotateBitmap(bitmap, rotationDegrees)
            val crop = ImageUtils.cropFace(upright, face.boundingBox)
            val embedding = embedder.embed(crop)
            runOnUiThread { promptAndSaveEnrollment(crop, embedding) }
            return
        }

        val threshold = repository.getThreshold()
        val uprightBitmap = ImageUtils.rotateBitmap(bitmap, rotationDegrees)
        val rects = faces.map { it.boundingBox }
        val labels = mutableListOf<String>()
        val personIds = mutableListOf<Int?>()
        var bestName: String? = null
        var bestDistance = Float.MAX_VALUE
        // Single bitmap crop pass per face
        for (f in faces) {
            val crop = ImageUtils.cropFace(uprightBitmap, f.boundingBox)
            val emb = embedder.embed(crop)
            val match = matcher.match(emb, threshold)
            if (match != null) {
                labels.add("${match.name} (%.2f)".format(match.distance))
                personIds.add(match.personId)
                if (match.distance < bestDistance) {
                    bestDistance = match.distance
                    bestName = match.name
                }
            } else {
                labels.add("Unknown")
                personIds.add(null)
            }
        }
        lastLabels = labels
        lastPersonIds = personIds
        runOnUiThread {
            overlayView.updateBoxes(rects.map { android.graphics.RectF(it) }, labels, personIds)
            topMatchText.text = if (bestName != null && bestDistance < Float.MAX_VALUE) {
                "%s (%.2f)".format(bestName, bestDistance)
            } else ""
        }
    }

    private fun showOverlayActions(personId: Int, name: String) {
        val options = arrayOf("Rename", "Delete")
        AlertDialog.Builder(this)
            .setTitle(name)
            .setItems(options) { d, which ->
                when (which) {
                    0 -> promptRenamePerson(personId, name)
                    1 -> confirmDeletePerson(personId, name)
                }
                d.dismiss()
            }
            .show()
    }

    private fun promptRenamePerson(id: Int, current: String) {
        val input = EditText(this)
        input.setText(current)
        AlertDialog.Builder(this)
            .setTitle("Rename")
            .setView(input)
            .setPositiveButton("Save") { d, _ ->
                val newName = input.text?.toString()?.trim().orEmpty()
                if (newName.isEmpty()) {
                    Toast.makeText(this, "Name required", Toast.LENGTH_SHORT).show()
                } else {
                    repository.renamePerson(id, newName)
                    matcher.load(repository.loadAllEmbeddings())
                    Toast.makeText(this, "Renamed to $newName", Toast.LENGTH_SHORT).show()
                }
                d.dismiss()
            }
            .setNegativeButton("Cancel") { d, _ -> d.dismiss() }
            .show()
    }

    private fun confirmDeletePerson(id: Int, name: String) {
        AlertDialog.Builder(this)
            .setTitle("Delete")
            .setMessage("Delete $name and all embeddings?")
            .setPositiveButton("Delete") { d, _ ->
                repository.deletePerson(id)
                matcher.load(repository.loadAllEmbeddings())
                Toast.makeText(this, "Deleted $name", Toast.LENGTH_SHORT).show()
                d.dismiss()
            }
            .setNegativeButton("Cancel") { d, _ -> d.dismiss() }
            .show()
    }

    private fun promptAndSaveEnrollment(thumbnail: Bitmap, embedding: FloatArray) {
        val input = EditText(this)
        input.hint = "Name"
        AlertDialog.Builder(this)
            .setTitle("Enroll Face")
            .setView(input)
            .setPositiveButton("Save") { d, _ ->
                val name = input.text?.toString()?.trim().orEmpty()
                if (name.isEmpty()) {
                    Toast.makeText(this, "Name required", Toast.LENGTH_SHORT).show()
                } else {
                    val personId = repository.addPerson(name)
                    repository.addEmbedding(personId, embedding, 1f)
                    repository.saveThumbnail(personId, thumbnail)
                    matcher.load(repository.loadAllEmbeddings())
                    Toast.makeText(this, "Enrolled $name", Toast.LENGTH_LONG).show()
                }
                d.dismiss()
            }
            .setNegativeButton("Cancel") { d, _ -> d.dismiss() }
            .show()
    }

    private fun captureAndSave() {
        val ic = imageCapture ?: run {
            Toast.makeText(this, "Capture unavailable", Toast.LENGTH_SHORT).show()
            return
        }
        val dir = java.io.File(filesDir, "captures").apply { mkdirs() }
        val outFile = java.io.File(dir, "capture_${System.currentTimeMillis()}.jpg")
        val opts = ImageCapture.OutputFileOptions.Builder(outFile).build()
        ic.takePicture(
            opts,
            cameraExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    runOnUiThread { promptNameAndSave(outFile) }
                }

                override fun onError(exception: ImageCaptureException) {
                    runOnUiThread {
                        Toast.makeText(this@MainActivity, "Capture error: ${exception.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        )
    }

    private fun promptNameAndSave(file: java.io.File) {
        val input = EditText(this)
        input.hint = "Optional name"
        AlertDialog.Builder(this)
            .setTitle("Name Photo")
            .setView(input)
            .setPositiveButton("Save") { d, _ ->
                val name = input.text?.toString()?.trim()
                try {
                    val id = repository.insertCapture(file, name)
                    tryMatchCaptureAsync(id, file)
                    Toast.makeText(this, "Photo saved", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(this, "Save failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
                d.dismiss()
            }
            .setNegativeButton("Skip") { d, _ ->
                try {
                    val id = repository.insertCapture(file, null)
                    tryMatchCaptureAsync(id, file)
                    Toast.makeText(this, "Photo saved", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(this, "Save failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
                d.dismiss()
            }
            .show()
    }

    private fun lockApp() {
        locked = true
        topMatchText.text = "Locked"
        cameraProviderRef?.unbindAll()
        if (BiometricAuth.isAvailable(this)) {
            BiometricAuth.authenticate(
                this,
                title = getString(R.string.app_name),
                subtitle = "Authenticate to unlock",
                onSuccess = {
                    locked = false
                    startCamera()
                    runOnUiThread { topMatchText.text = "" }
                },
                onFailOrCancel = {
                    // stay locked; user can try again via menu
                }
            )
        } else {
            Toast.makeText(this, "Biometric not available", Toast.LENGTH_LONG).show()
        }
    }

    private fun tryMatchCaptureAsync(captureId: Int, file: java.io.File) {
        cameraExecutor.execute {
            try {
                val bmp = android.graphics.BitmapFactory.decodeFile(file.absolutePath)
                if (bmp == null) return@execute
                val options = FaceDetectorOptions.Builder()
                    .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                    .build()
                val detector = FaceDetection.getClient(options)
                val image = InputImage.fromBitmap(bmp, 0)
                detector.process(image)
                    .addOnSuccessListener { faces ->
                        if (faces.isNullOrEmpty()) return@addOnSuccessListener
                        val face = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() } ?: faces.first()
                        val crop = ImageUtils.cropFace(bmp, face.boundingBox)
                        if (!embedder.isReady()) return@addOnSuccessListener
                        val emb = embedder.embed(crop)
                        val threshold = repository.getThreshold()
                        val match = matcher.match(emb, threshold)
                        if (match != null) {
                            repository.updateCapturePerson(captureId, match.personId)
                        }
                    }
                    .addOnCompleteListener { detector.close() }
            } catch (_: Throwable) {
                // Ignore matching failure; capture remains without match
            }
        }
    }
}
