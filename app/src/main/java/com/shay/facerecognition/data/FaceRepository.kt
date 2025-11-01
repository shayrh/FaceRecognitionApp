package com.shay.facerecognition.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.provider.BaseColumns
import java.io.File
import java.io.FileOutputStream

import java.nio.ByteBuffer
import java.nio.ByteOrder

data class Person(val id: Int, val name: String)
data class PersonWithCount(val person: Person, val count: Int)
data class EmbeddingRecord(val personId: Int, val name: String, val vector: FloatArray, val norm: Float)
data class Capture(
    val id: Int,
    val imagePath: String,
    val name: String?,
    val createdAt: Long,
    val matchedPersonName: String?
)

class FaceRepository(private val context: Context) {
    private val helper = DatabaseHelper(context)

    fun getThreshold(): Float {
        helper.readableDatabase.use { db ->
            db.rawQuery("SELECT value FROM settings WHERE key='threshold'", null).use { c ->
                if (c.moveToFirst()) return c.getString(0).toFloatOrNull() ?: DEFAULT_THRESHOLD
            }
        }
        return DEFAULT_THRESHOLD
    }

    fun setThreshold(value: Float) {
        helper.writableDatabase.use { db ->
            val cv = ContentValues().apply {
                put("key", "threshold")
                put("value", value.toString())
            }
            db.insertWithOnConflict("settings", null, cv, 5) // CONFLICT_REPLACE
        }
    }

    fun isBiometricRequired(): Boolean {
        helper.readableDatabase.use { db ->
            db.rawQuery("SELECT value FROM settings WHERE key='biometric_required'", null).use { c ->
                if (c.moveToFirst()) return c.getString(0) == "1"
            }
        }
        return false
    }

    fun setBiometricRequired(enabled: Boolean) {
        helper.writableDatabase.use { db ->
            val cv = ContentValues().apply {
                put("key", "biometric_required")
                put("value", if (enabled) "1" else "0")
            }
            db.insertWithOnConflict("settings", null, cv, 5)
        }
    }

    fun isAutoLockEnabled(): Boolean {
        helper.readableDatabase.use { db ->
            db.rawQuery("SELECT value FROM settings WHERE key='auto_lock_background'", null).use { c ->
                if (c.moveToFirst()) return c.getString(0) == "1"
            }
        }
        return false
    }

    fun setAutoLockEnabled(enabled: Boolean) {
        helper.writableDatabase.use { db ->
            val cv = ContentValues().apply {
                put("key", "auto_lock_background")
                put("value", if (enabled) "1" else "0")
            }
            db.insertWithOnConflict("settings", null, cv, 5)
        }
    }

    fun addPerson(name: String): Int {
        helper.writableDatabase.use { db ->
            val cv = ContentValues().apply {
                put("name", name)
                put("created_at", System.currentTimeMillis())
            }
            val id = db.insertOrThrow("person", null, cv)
            return id.toInt()
        }
    }

    fun renamePerson(id: Int, name: String) {
        helper.writableDatabase.use { db ->
            val cv = ContentValues().apply { put("name", name) }
            db.update("person", cv, "id=?", arrayOf(id.toString()))
        }
    }

    fun deletePerson(id: Int) {
        helper.writableDatabase.use { db ->
            db.delete("person", "id=?", arrayOf(id.toString()))
        }
    }

    fun addEmbedding(personId: Int, vector: FloatArray, norm: Float = 1f) {
        helper.writableDatabase.use { db ->
            val cv = ContentValues().apply {
                put("person_id", personId)
                put("vector", floatArrayToBlob(vector))
                put("norm", norm)
                put("created_at", System.currentTimeMillis())
            }
            db.insertOrThrow("embedding", null, cv)
        }
    }

    fun listPersons(): List<Person> = helper.readableDatabase.use { db ->
        db.rawQuery("SELECT id, name FROM person ORDER BY name", null).use { c ->
            val out = mutableListOf<Person>()
            while (c.moveToNext()) out.add(Person(c.getInt(0), c.getString(1)))
            out
        }
    }

    fun listPersonsWithCount(): List<PersonWithCount> = helper.readableDatabase.use { db ->
        db.rawQuery(
            "SELECT p.id, p.name, COUNT(e.id) FROM person p LEFT JOIN embedding e ON e.person_id=p.id GROUP BY p.id, p.name ORDER BY p.name",
            null
        ).use { c ->
            val out = mutableListOf<PersonWithCount>()
            while (c.moveToNext()) out.add(PersonWithCount(Person(c.getInt(0), c.getString(1)), c.getInt(2)))
            out
        }
    }

    fun loadAllEmbeddings(): List<EmbeddingRecord> = helper.readableDatabase.use { db ->
        db.rawQuery(
            "SELECT e.person_id, p.name, e.vector, e.norm FROM embedding e JOIN person p ON p.id=e.person_id",
            null
        ).use { c ->
            val out = mutableListOf<EmbeddingRecord>()
            while (c.moveToNext()) {
                val pid = c.getInt(0)
                val name = c.getString(1)
                val vec = blobToFloatArray(c, 2)
                val norm = c.getFloat(3)
                out.add(EmbeddingRecord(pid, name, vec, norm))
            }
            out
        }
    }

    fun saveThumbnail(personId: Int, bitmap: Bitmap): String {
        val dir = File(context.filesDir, "thumbnails").apply { mkdirs() }
        val file = File(dir, "person_${personId}.jpg")
        FileOutputStream(file).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, fos)
        }
        helper.writableDatabase.use { db ->
            val cv = ContentValues().apply {
                put("person_id", personId)
                put("image_path", file.absolutePath)
                put("created_at", System.currentTimeMillis())
            }
            db.insertWithOnConflict("thumbnail", null, cv, 5)
        }
        return file.absolutePath
    }

    fun saveCapture(bitmap: Bitmap): String {
        val dir = File(context.filesDir, "captures").apply { mkdirs() }
        val name = "capture_${System.currentTimeMillis()}.jpg"
        val file = File(dir, name)
        FileOutputStream(file).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 95, fos)
        }
        helper.writableDatabase.use { db ->
            val cv = ContentValues().apply {
                put("image_path", file.absolutePath)
                put("created_at", System.currentTimeMillis())
            }
            db.insertOrThrow("capture", null, cv)
        }
        return file.absolutePath
    }

    fun saveCaptureFile(file: File, name: String? = null): String {
        helper.writableDatabase.use { db ->
            val cv = ContentValues().apply {
                put("image_path", file.absolutePath)
                if (!name.isNullOrBlank()) put("name", name)
                put("created_at", System.currentTimeMillis())
            }
            db.insertOrThrow("capture", null, cv)
        }
        return file.absolutePath
    }

    fun insertCapture(file: File, name: String? = null): Int {
        helper.writableDatabase.use { db ->
            val cv = ContentValues().apply {
                put("image_path", file.absolutePath)
                if (!name.isNullOrBlank()) put("name", name)
                put("created_at", System.currentTimeMillis())
            }
            val id = db.insertOrThrow("capture", null, cv)
            return id.toInt()
        }
    }

    fun listCaptures(): List<Capture> = helper.readableDatabase.use { db ->
        db.rawQuery(
            "SELECT c.id, c.image_path, c.name, c.created_at, p.name FROM capture c LEFT JOIN person p ON p.id=c.person_id ORDER BY c.created_at DESC",
            null
        ).use { c ->
            val out = mutableListOf<Capture>()
            while (c.moveToNext()) {
                out.add(Capture(c.getInt(0), c.getString(1), c.getString(2), c.getLong(3), c.getString(4)))
            }
            out
        }
    }

    fun updateCaptureName(id: Int, name: String?) {
        helper.writableDatabase.use { db ->
            val cv = ContentValues()
            if (name.isNullOrBlank()) {
                cv.putNull("name")
            } else {
                cv.put("name", name)
            }
            db.update("capture", cv, "id=?", arrayOf(id.toString()))
        }
    }

    fun deleteCapture(id: Int) {
        helper.writableDatabase.use { db ->
            db.delete("capture", "id=?", arrayOf(id.toString()))
        }
    }

    fun updateCapturePerson(id: Int, personId: Int?) {
        helper.writableDatabase.use { db ->
            val cv = ContentValues()
            if (personId == null) cv.putNull("person_id") else cv.put("person_id", personId)
            db.update("capture", cv, "id=?", arrayOf(id.toString()))
        }
    }

    private fun floatArrayToBlob(vec: FloatArray): ByteArray {
        val bb = ByteBuffer.allocate(4 * vec.size).order(ByteOrder.LITTLE_ENDIAN)
        for (v in vec) bb.putFloat(v)
        return bb.array()
    }

    private fun blobToFloatArray(c: Cursor, columnIndex: Int): FloatArray {
        val blob = c.getBlob(columnIndex)
        val bb = ByteBuffer.wrap(blob).order(ByteOrder.LITTLE_ENDIAN)
        val out = FloatArray(blob.size / 4)
        for (i in out.indices) out[i] = bb.getFloat()
        return out
    }

    companion object {
        private const val DEFAULT_THRESHOLD = 1.0f // L2 distance threshold on normalized embeddings
    }
}
