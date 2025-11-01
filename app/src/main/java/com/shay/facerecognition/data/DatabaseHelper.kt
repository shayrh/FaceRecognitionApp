package com.shay.facerecognition.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class DatabaseHelper(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {
    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE person (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              name TEXT NOT NULL,
              created_at INTEGER NOT NULL
            );
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE embedding (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              person_id INTEGER NOT NULL,
              vector BLOB NOT NULL,
              norm REAL NOT NULL,
              created_at INTEGER NOT NULL,
              FOREIGN KEY(person_id) REFERENCES person(id) ON DELETE CASCADE
            );
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE thumbnail (
              person_id INTEGER PRIMARY KEY,
              image_path TEXT,
              created_at INTEGER NOT NULL,
              FOREIGN KEY(person_id) REFERENCES person(id) ON DELETE CASCADE
            );
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE capture (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              image_path TEXT NOT NULL,
              name TEXT,
              person_id INTEGER,
              created_at INTEGER NOT NULL,
              FOREIGN KEY(person_id) REFERENCES person(id) ON DELETE SET NULL
            );
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE settings (
              key TEXT PRIMARY KEY,
              value TEXT
            );
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS capture (
                  id INTEGER PRIMARY KEY AUTOINCREMENT,
                  image_path TEXT NOT NULL,
                  name TEXT,
                  created_at INTEGER NOT NULL
                );
                """.trimIndent()
            )
            // fall through to apply later migrations as needed
        }
        if (oldVersion < 3) {
            // Add optional name column if not present
            try { db.execSQL("ALTER TABLE capture ADD COLUMN name TEXT") } catch (_: Throwable) {}
        }
        if (oldVersion < 4) {
            try { db.execSQL("ALTER TABLE capture ADD COLUMN person_id INTEGER") } catch (_: Throwable) {}
            // Add foreign key behavior is not easily altered post-creation; acceptable for now
            return
        }
        // Fallback: drop and recreate (not expected in normal flow)
        db.execSQL("DROP TABLE IF EXISTS capture")
        db.execSQL("DROP TABLE IF EXISTS thumbnail")
        db.execSQL("DROP TABLE IF EXISTS embedding")
        db.execSQL("DROP TABLE IF EXISTS person")
        db.execSQL("DROP TABLE IF EXISTS settings")
        onCreate(db)
    }

    companion object {
        private const val DB_NAME = "faceid_local.db"
        private const val DB_VERSION = 4
    }
}
