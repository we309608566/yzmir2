package com.example.mir2tester

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class SavedCharacter(
    val characterId: String, val name: String, val job: Int, val mapId: String,
    val x: Int, val y: Int, val level: Int, val hp: Int, val mp: Int
)

class Mir2SaveStore(context: Context) : SQLiteOpenHelper(context, "mir2-local.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE characters(character_id TEXT PRIMARY KEY, name TEXT NOT NULL, job INTEGER NOT NULL, map_id TEXT NOT NULL, x INTEGER NOT NULL, y INTEGER NOT NULL, level INTEGER NOT NULL, hp INTEGER NOT NULL, mp INTEGER NOT NULL, updated_at INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE inventory(character_id TEXT NOT NULL, item_id TEXT NOT NULL, quantity INTEGER NOT NULL, PRIMARY KEY(character_id, item_id))")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) { }

    @Synchronized fun saveCharacter(value: SavedCharacter) {
        val row = ContentValues().apply {
            put("character_id", value.characterId); put("name", value.name); put("job", value.job)
            put("map_id", value.mapId); put("x", value.x); put("y", value.y)
            put("level", value.level); put("hp", value.hp); put("mp", value.mp)
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("characters", null, row, SQLiteDatabase.CONFLICT_REPLACE)
    }
    @Synchronized fun loadCharacter(characterId: String): SavedCharacter? =
        readableDatabase.query("characters", null, "character_id=?", arrayOf(characterId), null, null, null, "1").use { c ->
            if (!c.moveToFirst()) null else SavedCharacter(
                c.getString(c.getColumnIndexOrThrow("character_id")),
                c.getString(c.getColumnIndexOrThrow("name")), c.getInt(c.getColumnIndexOrThrow("job")),
                c.getString(c.getColumnIndexOrThrow("map_id")), c.getInt(c.getColumnIndexOrThrow("x")),
                c.getInt(c.getColumnIndexOrThrow("y")), c.getInt(c.getColumnIndexOrThrow("level")),
                c.getInt(c.getColumnIndexOrThrow("hp")), c.getInt(c.getColumnIndexOrThrow("mp"))
            )
        }
    @Synchronized fun saveInventory(characterId: String, items: Map<String, Int>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("inventory", "character_id=?", arrayOf(characterId))
            items.forEach { (itemId, quantity) ->
                if (quantity > 0) db.insert("inventory", null, ContentValues().apply {
                    put("character_id", characterId); put("item_id", itemId); put("quantity", quantity)
                })
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    @Synchronized fun loadInventory(characterId: String): Map<String, Int> {
        val result = linkedMapOf<String, Int>()
        readableDatabase.query("inventory", arrayOf("item_id", "quantity"), "character_id=?", arrayOf(characterId), null, null, "item_id").use { c ->
            while (c.moveToNext()) result[c.getString(0)] = c.getInt(1)
        }
        return result
    }
}
