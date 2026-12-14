package com.gym.tracker;

import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.UUID;
import org.json.JSONObject;

public final class PrivacyChecks extends Instrumentation {
    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            runChecks();
            result.putString("result", "PASS: registration, session, encrypted backup, restore, rollback, account removal");
            finish(-1, result);
        } catch (Throwable t) {
            result.putString("result", "FAIL: " + t.getClass().getSimpleName() + " at " + t.getStackTrace()[0]);
            finish(0, result);
        }
    }

    private void runChecks() throws Exception {
        Context ctx = getTargetContext();
        check(ctx.getPackageName().endsWith(".checks"));
        String id = "qa" + UUID.randomUUID().toString().substring(0, 7);
        String password = UUID.randomUUID().toString();
        check(Auth.register(ctx, id, "1234567") != null);
        check(Auth.passwordError("12345678") == null);
        check(Auth.backupPasswordError("12345678") != null);
        check(Auth.register(ctx, id, password) == null);
        Plans p = new Plans(ctx);
        long owner = p.db.userId();
        Sync.link(p.db, owner, id, "sample-value");
        String stored = Sync.account(p.db)[1];
        check(!stored.contains("sample-value") && SessionVault.open(owner, id, stored).equals("sample-value"));
        long day = p.create("Day", 2, "Week");
        Plans.Goal g = new Plans.Goal();
        g.name = "Bench";
        g.sets = 1;
        g.lo = g.hi = 8;
        g.weight = 55;
        g.step = 2.5;
        g.rest = 90;
        g.series.add(new double[]{55,8});
        p.save(day, g);
        p.sql.execSQL("INSERT INTO cardio(owner,routine,name,minutes,km) VALUES(?,?,?,?,?)",
                new Object[]{owner, day, "Bike", 12, 4});
        p.sql.execSQL("INSERT INTO cardio(owner,date,name,minutes,km,note) VALUES(?,?,?,?,?,?)",
                new Object[]{owner, LocalDate.now().toString(), "Bike", 21, 5, "sample"});
        byte[] file = TrainingBackup.export(p, password);
        JSONObject data = TrainingBackup.read(new ByteArrayInputStream(file), password);
        check(!data.toString().contains("sample-value"));
        file[file.length - 1] ^= 1;
        try {
            TrainingBackup.read(new ByteArrayInputStream(file), password);
            throw new AssertionError();
        } catch (javax.crypto.BadPaddingException expected) {
            check(true);
        }
        check(Auth.register(ctx, id + "b", password) == null);
        Plans b = new Plans(ctx);
        check(b.programs().isEmpty() && Sync.account(b.db) == null);
        TrainingBackup.restore(b, data);
        Plans.Day restored = b.days("Week").get(0);
        check(b.goals(restored).get(0).series.get(0)[0] == 55);
        check(Cardio.load(b, null, restored.id).get(0).minutes == 12);
        TrainingBackup.restore(b, data);
        check(b.programs().size() == 2 && Cardio.load(b, LocalDate.now(), 0).size() == 1);
        data.getJSONArray("cardio").getJSONObject(0).put("minutes", 0);
        try {
            TrainingBackup.restore(b, data);
            throw new AssertionError();
        } catch (java.io.IOException expected) {
            check(b.programs().size() == 2);
        }
        long second = b.db.userId();
        b.prefs.edit().putString("sample", "a").commit();
        b.db.eraseLocal(ctx, second);
        check(b.db.credentials(id + "b") == null && b.prefs.getAll().isEmpty());
        check(Auth.login(ctx, id, password) == null);
        check(p.db.userId() == owner && p.days("Week").size() == 1);
        check(Cardio.load(p, LocalDate.now(), 0).size() == 1);
        p.db.eraseLocal(ctx, owner);
        check(p.db.login() == null);
        byte[] salt = new byte[16];
        new java.security.SecureRandom().nextBytes(salt);
        java.util.Base64.Encoder encoder = java.util.Base64.getEncoder();
        String oldPassword = password.substring(0, 8);
        long legacy = p.db.createUser(id, encoder.encodeToString(salt),
                encoder.encodeToString(Auth.hash(oldPassword, salt, 50_000)));
        check(legacy > 0 && Auth.login(ctx, id, oldPassword) == null);
        check(p.db.credentials(id)[2].startsWith("v2:"));
        p.db.eraseLocal(ctx, legacy);
    }
}
