package com.example.gcjweighttracker;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteConstraintException;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

final class TrackerRepository extends SQLiteOpenHelper {
    private Long owner;

    TrackerRepository(Context context) {
        super(context, "tracker.db", null, 1);
    }

    @Override public void onConfigure(SQLiteDatabase db) {
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE accounts(id INTEGER PRIMARY KEY, name TEXT UNIQUE NOT NULL,"
                + " salt BLOB NOT NULL, verifier BLOB NOT NULL, goal INTEGER NOT NULL DEFAULT 1800)");
        db.execSQL("CREATE TABLE readings(owner INTEGER NOT NULL REFERENCES accounts(id),"
                + " day TEXT NOT NULL, weight INTEGER NOT NULL CHECK(weight>0), PRIMARY KEY(owner,day))");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        throw new IllegalStateException("Unsupported database upgrade");
    }

    private static byte[] derive(char[] password, byte[] salt) {
        PBEKeySpec spec = new PBEKeySpec(password, salt, 600000, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Password verification unavailable", e);
        } finally {
            spec.clearPassword();
        }
    }

    void authenticate(String name, char[] password, boolean create) {
        owner = null;
        if (name.isEmpty() || password.length == 0)
            throw new IllegalArgumentException("Enter a username and password.");
        if (create) {
            if (password.length < 8) throw new IllegalArgumentException("Use at least 8 password characters.");
            byte[] salt = new byte[16];
            new SecureRandom().nextBytes(salt);
            ContentValues row = new ContentValues();
            row.put("name", name);
            row.put("salt", salt);
            row.put("verifier", derive(password, salt));
            try {
                owner = getWritableDatabase().insertOrThrow("accounts", null, row);
            } catch (SQLiteConstraintException e) {
                throw new IllegalArgumentException("Username already in use.");
            }
            return;
        }
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT id,salt,verifier FROM accounts WHERE name=?", new String[]{name})) {
            if (!c.moveToFirst() || !MessageDigest.isEqual(derive(password, c.getBlob(1)), c.getBlob(2)))
                throw new IllegalArgumentException("Username or password is incorrect.");
            owner = c.getLong(0);
        }
    }

    void signOut() { owner = null; }

    private String account() {
        if (owner == null) throw new IllegalStateException("Sign in first.");
        return owner.toString();
    }

    int goal() {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT goal FROM accounts WHERE id=?",
                new String[]{account()})) {
            c.moveToFirst();
            return c.getInt(0);
        }
    }

    void saveGoal(int goal) {
        getWritableDatabase().execSQL("UPDATE accounts SET goal=? WHERE id=?", new Object[]{goal, account()});
    }

    void save(LocalDate date, int weight) {
        getWritableDatabase().execSQL("INSERT INTO readings(owner,day,weight) VALUES(?,?,?) "
                + "ON CONFLICT(owner,day) DO UPDATE SET weight=excluded.weight",
                new Object[]{account(), date.toString(), weight});
    }

    void delete(LocalDate date) {
        getWritableDatabase().delete("readings", "owner=? AND day=?", new String[]{account(), date.toString()});
    }

    List<WeightService.Entry> history() {
        List<WeightService.Entry> rows = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT day,weight FROM readings WHERE owner=? ORDER BY day DESC", new String[]{account()})) {
            while (c.moveToNext()) rows.add(new WeightService.Entry(LocalDate.parse(c.getString(0)), c.getInt(1)));
        }
        return rows;
    }
}
