package com.gym.tracker;

import android.content.Intent;
import android.database.Cursor;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ProfileFragment extends Fragment {

    private static final DateTimeFormatter SYNCED = DateTimeFormatter.ofPattern("d.MM.yyyy HH:mm");

    private final ExecutorService net = Executors.newSingleThreadExecutor();
    private Db db;
    private final DataControls data = new DataControls(this);
    private String pending;

    public ProfileFragment() {
        super(R.layout.fragment_profile);
    }

    @Override
    public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
        db = Db.get(requireContext());
        data.bind(view);
        MaterialButtonToggleGroup themes = view.findViewById(R.id.themes);
        themes.check(Palette.isBeige(requireContext()) ? R.id.beige_theme : R.id.blue_theme);
        themes.addOnButtonCheckedListener((group, id, checked) -> {
            if (checked) Palette.select(requireActivity(), id == R.id.beige_theme);
        });
        view.findViewById(R.id.log_weight).setOnClickListener(v -> weightDialog());
        view.findViewById(R.id.edit).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), OnboardingActivity.class)
                        .putExtra(OnboardingActivity.MODE, OnboardingActivity.EDIT)));
        Ui.text(view, R.id.account, "Вы вошли как " + Auth.user(requireContext()));
        view.findViewById(R.id.logout).setOnClickListener(v -> {
            Rest.cancel(requireContext());
            Auth.logout(requireContext());
            GymWidget.refresh(requireContext());
            startActivity(new Intent(requireContext(), AuthActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        });
        view.findViewById(R.id.cloud_sync).setOnClickListener(v -> {
            if (Sync.account(db) == null) cloudDialog();
            else sync();
        });
        view.findViewById(R.id.cloud_off).setOnClickListener(v -> {
            Sync.unlink(db, db.userId());
            showCloud(null);
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        if (db.userId() < 1) return;
        load();
        showCloud(pending);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        net.shutdownNow();
    }

    private void showCloud(String busy) {
        View v = requireView();
        for (int id : new int[]{R.id.logout, R.id.backup_save, R.id.backup_read, R.id.erase, R.id.blue_theme, R.id.beige_theme}) {
            v.findViewById(id).setEnabled(busy == null);
        }
        String[] account = Sync.account(db);
        MaterialButton action = v.findViewById(R.id.cloud_sync);
        action.setText(account == null ? "Подключить" : "Синхронизировать");
        action.setEnabled(busy == null);
        v.findViewById(R.id.cloud_off).setVisibility(account != null && busy == null ? View.VISIBLE : View.GONE);
        String status;
        if (busy != null) status = busy;
        else if (account == null) status = "Не подключено. Данные хранятся только на этом телефоне.";
        else status = "Аккаунт: " + account[0] + "\n" + (account[3] == null
                ? "Ещё не синхронизировано"
                : "Синхронизировано " + LocalDateTime.parse(account[3]).format(SYNCED));
        Ui.text(v, R.id.cloud_status, status);
    }

    private void cloudDialog() {
        View form = getLayoutInflater().inflate(R.layout.dialog_cloud, null);
        EditText login = form.findViewById(R.id.cloud_login);
        EditText password = form.findViewById(R.id.cloud_password);
        login.setText(Auth.user(requireContext()));
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Облако GymTracker")
                .setMessage("В облако попадут анкета, вес, упражнения, подходы и питание. Для нового аккаунта нужна фраза от 15 символов.")
                .setView(form)
                .setPositiveButton("Войти", (d, w) -> connect(false, login, password))
                .setNeutralButton("Создать аккаунт", (d, w) -> connect(true, login, password))
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void connect(boolean register, EditText loginInput, EditText passwordInput) {
        String login = loginInput.getText().toString().trim();
        String password = passwordInput.getText().toString();
        if (login.length() < 3 || password.length() < 6) {
            Toast.makeText(requireContext(), "Логин от 3 символов, пароль от 6", Toast.LENGTH_LONG).show();
            return;
        }
        if (register && Auth.passwordError(password) != null) {
            Toast.makeText(requireContext(), Auth.passwordError(password), Toast.LENGTH_LONG).show();
            return;
        }
        long owner = db.userId();
        background("Подключение… сервер может просыпаться до минуты", "Синхронизировано", () -> {
            Sync.link(db, owner, login, Cloud.token(register, login, password));
            Sync.run(db, owner);
        });
    }

    private void sync() {
        long owner = db.userId();
        background("Синхронизация… сервер может просыпаться до минуты", "Синхронизировано", () -> Sync.run(db, owner));
    }

    void background(String busy, String success, Job job) {
        if (pending != null) return;
        long owner = db.userId();
        String[] initial = Sync.account(db);
        pending = busy;
        showCloud(busy);
        View view = requireView();
        net.execute(() -> {
            String error = null;
            try {
                Sync.check(db, owner);
                job.run();
            } catch (Cloud.Unauthorized e) {
                synchronized (db) {
                    if (db.userId() == owner && java.util.Arrays.equals(initial, Sync.account(db))) Sync.unlink(db, owner);
                }
                error = e.getMessage();
            } catch (IOException e) {
                error = e.getMessage() == null ? "Нет связи с сервером" : e.getMessage();
            } catch (Exception e) {
                error = "Не удалось завершить операцию. Проверьте данные и повторите.";
            }
            boolean done = error == null;
            String message = done ? success : error;
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                pending = null;
                if (!isAdded() || view != getView()) return;
                if (db.userId() < 1) {
                    data.signedOut();
                    return;
                }
                if (db.userId() != owner) return;
                if (message != null) Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
                load();
                showCloud(null);
                if (done) data.finished();
            });
        });
    }

    interface Job {
        void run() throws Exception;
    }

    private void load() {
        View v = requireView();
        Coach.Person p = db.person();
        String shown = p.name.isEmpty() ? Auth.user(requireContext()) : p.name;
        Ui.text(v, R.id.avatar, Ui.initial(shown));
        Ui.text(v, R.id.title, shown);
        Ui.text(v, R.id.subtitle, "Цель: " + p.goal + " · " + p.perWeek + " "
                + Coach.plural(p.perWeek, "тренировка", "тренировки", "тренировок") + " в неделю");

        try (Cursor c = db.stats()) {
            c.moveToFirst();
            long workouts = c.getLong(0);
            long sets = c.getLong(1);
            double tonnage = c.getDouble(2);
            Ui.stat(v, R.id.stat_workouts, String.valueOf(workouts),
                    Coach.plural(workouts, "тренировка", "тренировки", "тренировок"));
            Ui.stat(v, R.id.stat_sets, String.valueOf(sets), Coach.plural(sets, "подход", "подхода", "подходов"));
            Ui.stat(v, R.id.stat_tonnage, tonnage >= 1000
                    ? Coach.kg(Math.round(tonnage / 100) / 10.0) + " т"
                    : Coach.kg(tonnage) + " кг", "поднято всего");
        }
        Ui.stat(v, R.id.stat_week, db.workoutsThisWeek() + " / " + p.perWeek, "на этой неделе");

        String info = p.weight > 0 ? Coach.kg(p.weight) + " кг" : "Вес ещё не записан";
        if (p.weight > 0 && p.height >= 100) info += " · ИМТ " + Coach.bmi(p.weight, p.height);
        Ui.text(v, R.id.bmi, info);
        ((ChartView) v.findViewById(R.id.weight_chart))
                .setPoints(db.bodyWeights(), "Записывайте вес, чтобы видеть динамику");

        StringBuilder about = new StringBuilder();
        about.append(p.sex).append(" · ").append(p.age).append(" ")
                .append(Coach.plural(p.age, "год", "года", "лет")).append(" · ").append(p.height).append(" см");
        if (p.target > 0) about.append("\nЖелаемый вес: ").append(Coach.kg(p.target)).append(" кг");
        about.append("\nОпыт: ").append(p.experience);
        if (!p.priorities.isEmpty()) about.append("\nПриоритет: ").append(String.join(", ", p.priorities));
        long kcal = Coach.calories(p);
        if (kcal > 0) about.append("\nНорма калорий: ≈ ").append(kcal).append(" ккал в день");
        Ui.text(v, R.id.about, about);
    }

    private void weightDialog() {
        View form = getLayoutInflater().inflate(R.layout.dialog_input, null);
        TextInputLayout box = form.findViewById(R.id.box);
        EditText input = form.findViewById(R.id.input);
        box.setHint("Вес тела, кг");
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        double last = db.lastBodyWeight();
        if (last > 0) input.setText(Coach.kg(last).replace(',', '.'));

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Вес сегодня")
                .setView(form)
                .setPositiveButton("Сохранить", (d, which) -> {
                    double w;
                    try {
                        w = Double.parseDouble(input.getText().toString().replace(',', '.'));
                    } catch (NumberFormatException e) {
                        w = 0;
                    }
                    if (w < 20 || w > 400) {
                        Toast.makeText(requireContext(), "Введите вес от 20 до 400 кг", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    db.setBodyWeight(w);
                    load();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }
}
