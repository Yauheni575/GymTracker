package com.gym.tracker;

import android.content.Intent;
import android.os.Bundle;
import android.widget.EditText;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputLayout;

import java.util.Locale;

public class AuthActivity extends AppCompatActivity {

    private boolean register;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Palette.apply(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_auth);
        findViewById(R.id.privacy_link).setOnClickListener(v -> DataControls.privacy(this));
        register = getIntent().getBooleanExtra("register", false);
        findViewById(R.id.primary).setOnClickListener(v -> submit());
        findViewById(R.id.secondary).setOnClickListener(v -> {
            if (register || answers() != null) {
                register = !register;
                render();
            } else {
                startActivity(new Intent(this, OnboardingActivity.class));
                finish();
            }
        });
        render();
    }

    private void render() {
        boolean answered = answers() != null;
        Ui.text(findViewById(android.R.id.content), R.id.auth_title, register ? "Почти готово!" : "С возвращением");
        Ui.text(findViewById(android.R.id.content), R.id.auth_subtitle, register
                ? "Создайте аккаунт, чтобы сохранить ответы и тренировки"
                : "Войдите, чтобы продолжить тренировки");
        ((MaterialButton) findViewById(R.id.primary)).setText(register ? "Создать аккаунт" : "Войти");
        ((MaterialButton) findViewById(R.id.secondary)).setText(register
                ? "Уже есть аккаунт? Войти"
                : answered ? "Нет аккаунта? Создать" : "Нет аккаунта? Пройти анкету");
        TextInputLayout box = findViewById(R.id.password_box);
        box.setError(null);
        box.setHelperText(register ? "От 15 символов, до 72 байт" : null);
    }

    private void submit() {
        EditText loginField = findViewById(R.id.login);
        EditText passwordField = findViewById(R.id.password);
        String login = loginField.getText().toString().trim().toLowerCase(Locale.ROOT);
        String password = passwordField.getText().toString();
        boolean create = register;
        Coach.Person person = answers();
        findViewById(R.id.primary).setEnabled(false);
        findViewById(R.id.secondary).setEnabled(false);
        new Thread(() -> {
            String error = create ? Auth.register(this, login, password) : Auth.login(this, login, password);
            if (error == null && create && person != null) Db.get(this).saveProfile(person);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                findViewById(R.id.primary).setEnabled(true);
                findViewById(R.id.secondary).setEnabled(true);
                ((TextInputLayout) findViewById(R.id.password_box)).setError(error);
                if (error == null) startActivity(new Intent(this, MainActivity.class).putExtra("chooseProgram", create)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            });
        }).start();
    }

    private Coach.Person answers() {
        return (Coach.Person) getIntent().getSerializableExtra("person");
    }
}
