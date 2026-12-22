package com.fazli.vispar

import android.content.ContentValues
import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.fazli.vispar.core.KeyValueStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TABLE = "catalystLocalStorage"

/** A row is read in pieces: Android cannot hand over more than about 2 MB of one at a time. */
private const val PIECE = 400_000

/**
 * The store of the Expo app (AsyncStorage): the same file, table and version, so an update keeps the
 * library and going back does too.
 */
class RkStorage(context: Context) : KeyValueStore {
    /** Android's own answer to a damaged file is to delete it. Nothing here may delete the library. */
    private val keepDamagedFile = DatabaseErrorHandler { }

    private val helper = object : SQLiteOpenHelper(context.applicationContext, "RKStorage", null, 1, keepDamagedFile) {
        override fun onCreate(db: SQLiteDatabase) = db.execSQL("CREATE TABLE $TABLE (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    override suspend fun get(key: String): String? = withContext(Dispatchers.IO) {
        val db = helper.readableDatabase
        val length = db.rawQuery("SELECT length(value) FROM $TABLE WHERE key = ?", arrayOf(key)).use { if (it.moveToFirst()) it.getInt(0) else null }
            ?: return@withContext null
        val text = StringBuilder(length)
        // SQLite counts characters from 1.
        for (start in 1..length step PIECE) {
            db.rawQuery("SELECT substr(value, $start, $PIECE) FROM $TABLE WHERE key = ?", arrayOf(key)).use {
                check(it.moveToFirst()) { "$key went away while it was read" }
                text.append(it.getString(0))
            }
        }
        text.toString()
    }

    override suspend fun set(key: String, value: String) = withContext(Dispatchers.IO) {
        val row = ContentValues().apply {
            put("key", key)
            put("value", value)
        }
        helper.writableDatabase.insertWithOnConflict(TABLE, null, row, SQLiteDatabase.CONFLICT_REPLACE).let { check(it != -1L) { "$key was not written" } }
    }
}
