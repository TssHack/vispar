package com.fazli.vispar

import android.content.ContentValues
import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteOpenHelper
import com.fazli.vispar.core.KeyValueStore
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val FILE = "RKStorage"
private const val TABLE = "catalystLocalStorage"

/** A row is read in pieces: Android cannot hand over more than about 2 MB of one at a time. */
private const val PIECE = 400_000

/**
 * The store of the Expo app (AsyncStorage): the same file, table and version, so an update keeps the
 * library and going back does too.
 */
class RkStorage(private val context: Context) : KeyValueStore {
    /** Android's own answer to a damaged file is to delete it. Nothing here may delete the library. */
    private val keepDamagedFile = DatabaseErrorHandler { }
    private val file = context.getDatabasePath(FILE)
    private val fresh = File("$file.new")
    private var helper = open()

    private fun open(): SQLiteOpenHelper {
        // The repair was cut off just before its last step.
        if (!file.exists() && fresh.exists()) fresh.renameTo(file)
        return open(FILE)
    }

    private fun open(name: String) = object : SQLiteOpenHelper(context.applicationContext, name, null, 1, keepDamagedFile) {
        override fun onCreate(db: SQLiteDatabase) = db.execSQL("CREATE TABLE $TABLE (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    /** With a damaged file nothing could ever be saved again: it is put aside, and the app goes on with what can still be read. */
    private suspend fun <T> use(run: (SQLiteOpenHelper) -> T): T = withContext(Dispatchers.IO) {
        synchronized(this@RkStorage) {
            try {
                run(helper)
            } catch (_: SQLiteDatabaseCorruptException) {
                startOver()
                run(helper)
            }
        }
    }

    /** What can be read is in a file of its own before the damaged one is touched. If any of it fails, that one stays, and this throws. */
    private fun startOver() {
        val rest = LinkedHashMap<String, String>()
        runCatching {
            val keys = helper.readableDatabase.rawQuery("SELECT key FROM $TABLE", null).use { generateSequence { if (it.moveToNext()) it.getString(0) else null }.toList() }
            for (key in keys) runCatching { read(helper, key)?.let { rest[key] = it } }
        }
        helper.close()
        try {
            SQLiteDatabase.deleteDatabase(fresh)
            val to = open(fresh.name)
            try {
                val db = to.writableDatabase
                db.beginTransaction()
                try {
                    rest.forEach { (key, value) -> write(to, key, value) }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            } finally {
                to.close()
            }
            // The file itself last: a journal without its file is harmless, but not one beside a new file.
            for (end in listOf("-journal", "-wal", "-shm", "")) {
                val part = File("$file$end")
                if (!part.exists()) continue
                // The first damaged file is the one with the most in it.
                val aside = File("$file.damaged$end")
                check(if (aside.exists()) part.delete() else part.renameTo(aside)) { "$part cannot be put aside" }
            }
            check(fresh.renameTo(file)) { "the new store cannot be put in place" }
        } finally {
            helper = open()
        }
    }

    private fun read(from: SQLiteOpenHelper, key: String): String? {
        val db = from.readableDatabase
        val length = db.rawQuery("SELECT length(value) FROM $TABLE WHERE key = ?", arrayOf(key)).use { if (it.moveToFirst()) it.getInt(0) else null } ?: return null
        val text = StringBuilder(length)
        // SQLite counts characters from 1.
        for (start in 1..length step PIECE) {
            db.rawQuery("SELECT substr(value, $start, $PIECE) FROM $TABLE WHERE key = ?", arrayOf(key)).use {
                check(it.moveToFirst()) { "$key went away while it was read" }
                text.append(it.getString(0))
            }
        }
        return text.toString()
    }

    private fun write(to: SQLiteOpenHelper, key: String, value: String) {
        val row = ContentValues().apply {
            put("key", key)
            put("value", value)
        }
        check(to.writableDatabase.insertWithOnConflict(TABLE, null, row, SQLiteDatabase.CONFLICT_REPLACE) != -1L) { "$key was not written" }
    }

    override suspend fun get(key: String): String? = use { read(it, key) }
    override suspend fun set(key: String, value: String) = use { write(it, key, value) }
    override suspend fun <T> apart(run: () -> T): T = withContext(Dispatchers.Default) { run() }
}
