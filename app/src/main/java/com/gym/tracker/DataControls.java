package com.gym.tracker;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.LocalDate;
import java.util.Arrays;

final class DataControls {
    private final ProfileFragment screen;
    private final ActivityResultLauncher<String> create;
    private final ActivityResultLauncher<String[]> open;
    private byte[] encrypted;
    private JSONObject preview;
    private boolean chooseLocation;
    private boolean refresh;
    private long owner;

    DataControls(ProfileFragment screen) {
        this.screen = screen;
        create = screen.registerForActivityResult(new ActivityResultContracts.CreateDocument("application/octet-stream"), this::write);
        open = screen.registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
            if (uri != null && sameUser()) password(uri);
        });
    }

    void bind(View view) {
        view.findViewById(R.id.privacy).setOnClickListener(v -> privacy(v.getContext()));
        view.findViewById(R.id.backup_save).setOnClickListener(v -> {
            owner = Db.get(v.getContext()).userId();
            password(null);
        });
        view.findViewById(R.id.backup_read).setOnClickListener(v -> {
            owner = Db.get(v.getContext()).userId();
            open.launch(new String[]{"*/*"});
        });
        view.findViewById(R.id.erase).setOnClickListener(v -> chooseRemoval());
    }

    static void privacy(Context context) {
        new MaterialAlertDialogBuilder(context).setTitle("Конфиденциальность")
                .setMessage(R.string.privacy_text).setPositiveButton("Закрыть", null).show();
    }

    private boolean sameUser() {
        if (screen.isAdded() && owner > 0 && owner == Db.get(screen.requireContext()).userId()) return true;
        if (screen.isAdded()) Toast.makeText(screen.requireContext(), "Откройте копию заново", Toast.LENGTH_LONG).show();
        return false;
    }

    private EditText secret(Panel panel, String hint) {
        EditText field = new EditText(screen.requireContext());
        field.setHint(hint);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setSaveEnabled(false);
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        panel.box.addView(field);
        return field;
    }

    private void password(Uri uri) {
        Context context = screen.requireContext();
        Plans p = new Plans(context);
        boolean save = uri == null;
        Panel panel = new Panel(context);
        EditText password = secret(panel, "Пароль копии");
        EditText repeat = save ? secret(panel, "Повторите пароль") : null;
        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(save ? "Новая копия" : "Открыть копию")
                .setMessage(save ? "Сохранятся программы, кардио и заметки к нему. Задайте отдельную фразу от 15 символов. Без неё восстановление невозможно."
                        : "Введите пароль, который вы задали для этого файла.")
                .setView(panel.box).setNegativeButton("Отмена", null)
                .setPositiveButton(save ? "Выбрать папку" : "Открыть", null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String phrase = password.getText().toString();
            if (save && Auth.backupPasswordError(phrase) != null) {
                password.setError(Auth.backupPasswordError(phrase));
                return;
            }
            if (save && !phrase.equals(repeat.getText().toString())) {
                repeat.setError("Пароли не совпадают");
                return;
            }
            dialog.dismiss();
            if (save) {
                screen.background("Шифрование…", null, () -> {
                    encrypted = TrainingBackup.export(p, phrase);
                    chooseLocation = true;
                });
            } else {
                screen.background("Открытие копии…", null, () -> {
                    try (InputStream input = context.getContentResolver().openInputStream(uri)) {
                        if (input == null) throw new IOException();
                        preview = TrainingBackup.read(input, phrase);
                    } catch (Exception e) {
                        preview = null;
                        throw new IOException("Неверный пароль или файл повреждён");
                    }
                });
            }
        });
    }

    private void write(Uri uri) {
        byte[] file = encrypted;
        encrypted = null;
        if (uri == null) return;
        if (!sameUser() || file == null) return;
        Context context = screen.requireContext();
        screen.background("Сохранение…", "Копия сохранена", () -> {
            try (OutputStream out = context.getContentResolver().openOutputStream(uri, "wt")) {
                if (out == null) throw new IOException("Не удалось открыть файл");
                out.write(file);
            }
        });
    }

    void finished() {
        if (chooseLocation) {
            chooseLocation = false;
            create.launch("GymTracker-" + LocalDate.now() + ".gym");
        } else if (preview != null) {
            JSONObject data = preview;
            preview = null;
            Plans p = new Plans(screen.requireContext());
            if (!sameUser() || data.optJSONArray("days") == null || data.optJSONArray("cardio") == null) return;
            new MaterialAlertDialogBuilder(screen.requireContext()).setTitle("Добавить данные в " + p.db.login() + "?")
                    .setMessage("Дней программы — " + data.optJSONArray("days").length()
                            + ". Записей кардио — " + data.optJSONArray("cardio").length()
                            + ". Текущие программы сохранятся. Для совпадающих названий будут созданы копии.")
                    .setNegativeButton("Отмена", null).setPositiveButton("Добавить", (d,w) ->
                            screen.background("Восстановление…", "Копия восстановлена", () -> {
                                TrainingBackup.restore(p, data);
                                refresh = true;
                            })).show();
        } else if (refresh) {
            refresh = false;
            screen.requireActivity().recreate();
        }
    }

    private void chooseRemoval() {
        Context context = screen.requireContext();
        Db db = Db.get(context);
        owner = db.userId();
        String[] cloud = Sync.account(db);
        String[] options = cloud == null ? new String[]{"Только на телефоне"}
                : new String[]{"Только на телефоне", "Только в облаке", "На телефоне и в облаке"};
        new MaterialAlertDialogBuilder(context).setTitle("Где удалить аккаунт?")
                .setItems(options, (d,index) -> confirmRemoval(db, cloud, index != 1, index != 0))
                .setNegativeButton("Отмена", null).show();
    }

    private void confirmRemoval(Db db, String[] account, boolean local, boolean remote) {
        Context context = screen.requireContext();
        String login = db.login();
        Panel panel = new Panel(context);
        EditText phone = local ? secret(panel, "Пароль на телефоне") : null;
        EditText cloud = remote ? secret(panel, "Пароль облака") : null;
        String scope = (local ? "Профиль «" + login + "» и его записи на телефоне будут удалены. " : "Дневник на телефоне останется. ")
                + (remote ? "Облачный аккаунт «" + account[0] + "» и данные на сервере будут удалены."
                        : "Облачный аккаунт останется. Для удаления из облака сначала подключите его.");
        new MaterialAlertDialogBuilder(context).setTitle("Подтвердите удаление")
                .setMessage(scope + " Фотографии в галерее и файлы копий сохранятся.")
                .setView(panel.box).setNegativeButton("Отмена", null)
                .setPositiveButton("Продолжить", (d,w) -> {
                    String localPass = local ? phone.getText().toString() : "";
                    String remotePass = remote ? cloud.getText().toString() : "";
                    new MaterialAlertDialogBuilder(context).setTitle("Точно удалить?")
                            .setMessage(scope + " Это действие необратимо.")
                            .setNegativeButton("Отмена", null)
                            .setPositiveButton("Удалить", (confirm,button) -> {
                                if (!sameUser()) return;
                                long id = owner;
                                screen.background("Удаление…", "Аккаунт удалён", () -> {
                                    if (local && !Auth.matches(db.credentials(login), localPass))
                                        throw new IOException("Проверьте пароль на телефоне");
                                    if (remote) {
                                        Sync.check(db, id);
                                        if (!Arrays.equals(account, Sync.account(db))) throw new IOException("Подключение изменилось");
                                        Cloud.erase(SessionVault.open(id, account[0], account[1]), remotePass);
                                        Sync.unlink(db, id);
                                    }
                                    if (local) {
                                        synchronized (db) {
                                            Sync.check(db, id);
                                            Rest.cancel(context);
                                            db.eraseLocal(context, id);
                                            GymWidget.refresh(context);
                                        }
                                    }
                                });
                            }).show();
                }).show();
    }

    void signedOut() {
        screen.startActivity(new Intent(screen.requireContext(), AuthActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
    }
}
