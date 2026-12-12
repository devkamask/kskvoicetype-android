package io.kskvoicetype.android;

import android.content.ContentValues;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

final class DictationHistory extends SQLiteOpenHelper {
    static final String CHANGED = "io.kskvoicetype.android.HISTORY_CHANGED";
    static final int DEFAULT_LIMIT = 5;
    static final int MAX_LIMIT = 100;
    private static DictationHistory instance;

    record Entry(String text, long time) {}
    record Snapshot(int limit, List<Entry> entries) {}

    static synchronized DictationHistory get(Context context) {
        if (instance == null) {
            instance = new DictationHistory(context.getApplicationContext(), "dictation-history.db");
        }
        return instance;
    }

    DictationHistory(Context context, String databaseName) {
        super(context, databaseName, null, 1);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE history (id INTEGER PRIMARY KEY, session TEXT UNIQUE NOT NULL,"
                + " text TEXT NOT NULL, time INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE settings (id INTEGER PRIMARY KEY CHECK (id = 1),"
                + " history_limit INTEGER NOT NULL)");
        db.execSQL("INSERT INTO settings VALUES (1, ?)", new Object[]{DEFAULT_LIMIT});
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        throw new IllegalStateException("Missing history database migration");
    }

    boolean save(String session, String text) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues values = new ContentValues();
            values.put("session", session);
            values.put("text", text);
            values.put("time", System.currentTimeMillis());
            long id = db.insertWithOnConflict("history", null, values, SQLiteDatabase.CONFLICT_IGNORE);
            if (id != -1) {
                trim(db, limit(db));
            }
            db.setTransactionSuccessful();
            return id != -1;
        } finally {
            db.endTransaction();
        }
    }

    void setLimit(int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new IllegalArgumentException("Invalid history limit");
        }
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.execSQL("UPDATE settings SET history_limit = ? WHERE id = 1", new Object[]{limit});
            trim(db, limit);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    Snapshot read() {
        SQLiteDatabase db = getReadableDatabase();
        List<Entry> entries = new ArrayList<>();
        try (var rows = db.rawQuery("SELECT text, time FROM history ORDER BY id DESC", null)) {
            while (rows.moveToNext()) {
                entries.add(new Entry(rows.getString(0), rows.getLong(1)));
            }
        }
        return new Snapshot(limit(db), entries);
    }

    private static int limit(SQLiteDatabase db) {
        try (var row = db.rawQuery("SELECT history_limit FROM settings WHERE id = 1", null)) {
            if (!row.moveToFirst()) {
                throw new IllegalStateException("Missing history settings");
            }
            return row.getInt(0);
        }
    }

    private static void trim(SQLiteDatabase db, int limit) {
        db.execSQL("DELETE FROM history WHERE id IN"
                + " (SELECT id FROM history ORDER BY id DESC LIMIT -1 OFFSET ?)", new Object[]{limit});
    }
}
