package com.gym.tracker;

import android.content.ContentValues;
import android.database.Cursor;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

final class TrainingBackup {
    private static final int LIMIT = 8 * 1024 * 1024;
    private static final byte[] FORMAT = {'G','Y','M',1};

    private static Cipher cipher(int mode, String password, byte[] header) throws Exception {
        byte[] key = Auth.hash(password, Arrays.copyOfRange(header, 4, 20), 600_000);
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, header, 20, 12));
            c.updateAAD(header);
            return c;
        } finally {
            Arrays.fill(key, (byte) 0);
        }
    }

    static byte[] export(Plans p, String password) throws Exception {
        JSONObject data;
        synchronized (p.db) {
            Sync.check(p.db, Long.parseLong(p.user));
            p.sql.beginTransactionNonExclusive();
            try {
                data = snapshot(p);
                p.sql.setTransactionSuccessful();
            } finally {
                p.sql.endTransaction();
            }
        }
        byte[] plain = data.toString().getBytes(StandardCharsets.UTF_8);
        if (plain.length > LIMIT - 48) throw new IOException("Копия больше 8 МБ");
        byte[] header = new byte[32];
        new SecureRandom().nextBytes(header);
        System.arraycopy(FORMAT, 0, header, 0, FORMAT.length);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        output.write(header);
        output.write(cipher(Cipher.ENCRYPT_MODE, password, header).doFinal(plain));
        return output.toByteArray();
    }

    static JSONObject read(InputStream input, String password) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int n; (n = input.read(buffer)) != -1;) {
            if (out.size() + n > LIMIT) throw new IOException("Файл больше 8 МБ");
            out.write(buffer, 0, n);
        }
        byte[] file = out.toByteArray();
        if (file.length < 48 || !Arrays.equals(FORMAT, Arrays.copyOf(file, 4)))
            throw new IOException("Выберите копию GymTracker");
        Cipher c = cipher(Cipher.DECRYPT_MODE, password, Arrays.copyOf(file, 32));
        return new JSONObject(new String(c.doFinal(file, 32, file.length - 32), StandardCharsets.UTF_8));
    }

    private static JSONObject snapshot(Plans p) throws Exception {
        JSONArray days = new JSONArray();
        try (Cursor rows = p.sql.rawQuery("SELECT id,program,title,weekday,hidden FROM routine WHERE owner=? ORDER BY id",
                new String[]{p.user})) {
            while (rows.moveToNext()) {
                Plans.Day day = new Plans.Day();
                day.id = rows.getLong(0);
                JSONArray goals = new JSONArray();
                for (Plans.Goal g : p.goals(day)) {
                    JSONArray sets = new JSONArray();
                    for (double[] set : g.series) sets.put(new JSONArray().put(set[0]).put((int)set[1]));
                    goals.put(new JSONObject().put("name", g.name).put("sets", g.sets).put("lo", g.lo)
                            .put("hi", g.hi).put("weight", g.weight).put("step", g.step).put("rest", g.rest)
                            .put("kind", g.kind).put("series", sets));
                }
                days.put(new JSONObject().put("id", day.id).put("program", rows.getString(1))
                        .put("title", rows.getString(2)).put("weekday", rows.getInt(3))
                        .put("hidden", rows.getInt(4)).put("goals", goals));
            }
        }
        JSONArray cardio = new JSONArray();
        try (Cursor c = p.sql.rawQuery("SELECT id,date,routine,source,name,minutes,km,note FROM cardio WHERE owner=? ORDER BY date IS NOT NULL,id",
                new String[]{p.user})) {
            while (c.moveToNext()) {
                cardio.put(new JSONObject().put("id", c.getLong(0)).put("date", c.getString(1))
                        .put("day", c.getLong(2)).put("source", c.getLong(3)).put("name", c.getString(4))
                        .put("minutes", c.getInt(5)).put("km", c.getDouble(6)).put("note", c.getString(7)));
            }
        }
        return new JSONObject().put("days", days).put("cardio", cardio);
    }

    private static void require(boolean valid) throws IOException {
        if (!valid) throw new IOException("Некорректные данные копии");
    }

    private static String text(JSONObject obj, String key) throws Exception {
        String s = obj.getString(key);
        require(!s.trim().isEmpty() && s.length() <= 4096);
        return s;
    }

    static void restore(Plans p, JSONObject data) throws Exception {
        synchronized (p.db) {
            Sync.check(p.db, Long.parseLong(p.user));
            if (p.start() != 0) throw new IOException("Сначала завершите тренировку");
            p.sql.beginTransaction();
            try {
                Map<Long,Long> days = new HashMap<>();
                Map<String,String> names = new HashMap<>();
                JSONArray list = data.getJSONArray("days");
                for (int i = 0; i < list.length(); i++) {
                    JSONObject row = list.getJSONObject(i);
                    String group = text(row, "program");
                    String program = names.computeIfAbsent(group, p::available);
                    int weekday = row.getInt("weekday");
                    require(weekday >= 0 && weekday <= 7 && row.getLong("id") > 0);
                    long day = p.create(text(row, "title"), weekday, program);
                    require(days.put(row.getLong("id"), day) == null);
                    if (row.getInt("hidden") == 1) p.sql.execSQL("UPDATE routine SET hidden=1 WHERE id=?", new Object[]{day});
                    JSONArray goals = row.getJSONArray("goals");
                    for (int n = 0; n < goals.length(); n++) {
                        p.save(day, goal(goals.getJSONObject(n)));
                    }
                }
                importCardio(p, days, data.getJSONArray("cardio"));
                p.sql.setTransactionSuccessful();
            } finally {
                p.sql.endTransaction();
            }
        }
    }

    private static Plans.Goal goal(JSONObject obj) throws Exception {
        Plans.Goal g = new Plans.Goal();
        g.name = text(obj, "name");
        g.sets = obj.getInt("sets");
        g.lo = obj.getInt("lo");
        g.hi = obj.getInt("hi");
        g.weight = obj.getDouble("weight");
        g.step = obj.getDouble("step");
        g.rest = obj.getInt("rest");
        g.kind = obj.getInt("kind");
        require(g.sets > 0 && g.sets <= 10000 && g.lo > 0 && g.lo <= g.hi && g.hi <= 1000
                && g.weight >= -1 && g.weight <= 1000 && g.step > 0 && g.step <= 100
                && g.rest >= 0 && g.rest <= 3600 && g.kind >= 0 && g.kind < LoadRule.TYPES.length);
        JSONArray sets = obj.getJSONArray("series");
        for (int n = 0; n < sets.length(); n++) {
            JSONArray set = sets.getJSONArray(n);
            double kg = set.getDouble(0);
            int reps = set.getInt(1);
            require(kg >= 0 && kg <= 1000 && reps > 0 && reps <= 1000);
            g.series.add(new double[]{kg, reps});
        }
        return g;
    }

    private static void importCardio(Plans p, Map<Long,Long> days, JSONArray items) throws Exception {
        Map<Long,Long> templates = new HashMap<>();
        Map<String,Integer> existing = new HashMap<>();
        for (int n = 0; n < items.length(); n++) {
            JSONObject item = items.getJSONObject(n);
            ContentValues v = new ContentValues();
            v.put("owner", p.user);
            String name = text(item, "name");
            int minutes = item.getInt("minutes");
            double km = item.getDouble("km");
            String note = item.getString("note");
            require(minutes >= 1 && minutes <= 1440 && km >= 0 && km <= 5000 && note.length() <= 65536);
            v.put("name", name);
            v.put("minutes", minutes);
            v.put("km", km);
            v.put("note", note);
            long day = item.getLong("day");
            if (day > 0) {
                require(days.containsKey(day) && !item.has("date"));
                v.put("routine", days.get(day));
            } else {
                String date = LocalDate.parse(item.getString("date")).toString();
                v.put("date", date);
                Long source = templates.get(item.getLong("source"));
                if (source != null) v.put("source", source);
                String[] args = {p.user, date, name, String.valueOf(minutes), String.valueOf(km), note};
                String key = new JSONArray(Arrays.asList(args)).toString();
                int left = existing.computeIfAbsent(key, k -> (int) android.database.DatabaseUtils.longForQuery(p.sql,
                        "SELECT count(*) FROM cardio WHERE owner=? AND date=? AND name=? AND minutes=? AND km=? AND note=?", args));
                if (left > 0) {
                    existing.put(key, left - 1);
                    continue;
                }
            }
            long id = p.sql.insertOrThrow("cardio", null, v);
            if (day > 0) templates.put(item.getLong("id"), id);
        }
    }
}
