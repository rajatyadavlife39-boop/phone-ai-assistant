package com.example.phoneai

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class PersonalMemoryDatabase(context: Context) :
    SQLiteOpenHelper(context, "rj_ai_memory.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE memories (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "note TEXT NOT NULL, created_at INTEGER NOT NULL)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun readAll(): List<String> {
        val notes = mutableListOf<String>()
        readableDatabase.query("memories", arrayOf("note"), null, null, null, null, "created_at DESC")
            .use { cursor ->
                while (cursor.moveToNext()) notes.add(cursor.getString(0))
            }
        return notes
    }

    fun replaceAll(notes: List<String>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("memories", null, null)
            notes.map(String::trim).filter(String::isNotEmpty).forEach { note ->
                db.insertOrThrow(
                    "memories",
                    null,
                    ContentValues().apply {
                        put("note", note)
                        put("created_at", System.currentTimeMillis())
                    }
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun clear() {
        writableDatabase.delete("memories", null, null)
    }
}
