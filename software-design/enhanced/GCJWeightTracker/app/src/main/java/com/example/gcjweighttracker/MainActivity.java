package com.example.gcjweighttracker;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.TextView;
import android.widget.Toast;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int SMS_REQUEST = 100;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MM/dd/yyyy", Locale.US);
    private final ExecutorService authWorker = Executors.newSingleThreadExecutor();
    private TrackerRepository repository;
    private LocalDate selectedDate;
    private int goalWeight;
    private boolean smsOptIn;
    private String phoneNumber = "";
    private String currentScreen = "login";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        repository = new TrackerRepository(this);
        showLogin();
    }

    @Override protected void onDestroy() {
        authWorker.execute(repository::close);
        authWorker.shutdown();
        super.onDestroy();
    }

    // Apply system-bar spacing to each screen.
    private void openScreen(int layout, String screenName) {
        currentScreen = screenName;
        setContentView(layout);

        View root = findViewById(R.id.screenRoot);

        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(
                    insets.getSystemWindowInsetLeft(),
                    insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(),
                    insets.getSystemWindowInsetBottom()
            );
            return insets;
        });

        root.requestApplyInsets();
    }

    private void showLogin() {
        openScreen(R.layout.activity_main, "login");

        EditText username = findViewById(R.id.usernameInput);
        EditText password = findViewById(R.id.passwordInput);

        repository.signOut();
        smsOptIn = false;
        phoneNumber = "";
        selectedDate = LocalDate.now();
        View login = findViewById(R.id.loginButton);
        View create = findViewById(R.id.createAccountButton);
        View.OnClickListener submit = button -> {
            String name = username.getText().toString().trim();
            char[] secret = password.getText().toString().toCharArray();
            boolean registering = button == create;
            login.setEnabled(false);
            create.setEnabled(false);
            authWorker.execute(() -> {
                String error = null;
                try {
                    repository.authenticate(name, secret, registering);
                } catch (IllegalArgumentException e) {
                    error = e.getMessage();
                } catch (android.database.SQLException | IllegalStateException e) {
                    error = "Unable to open account. Please try again.";
                } finally {
                    Arrays.fill(secret, (char) 0);
                }
                String result = error;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    login.setEnabled(true);
                    create.setEnabled(true);
                    if (result == null) {
                        password.setText("");
                        showWeights();
                    } else {
                        password.setError(result);
                    }
                });
            });
        };
        login.setOnClickListener(submit);
        create.setOnClickListener(submit);
    }

    private void showWeights() {
        openScreen(R.layout.activity_weights, "weights");

        EditText goalInput = findViewById(R.id.goalInput);
        EditText weightInput = findViewById(R.id.weightInput);
        Button dateButton = findViewById(R.id.dateButton);

        goalWeight = repository.goal();
        goalInput.setText(WeightService.pounds(goalWeight));
        dateButton.setText(DATE.format(selectedDate));

        dateButton.setOnClickListener(view -> {
            DatePickerDialog picker = new DatePickerDialog(
                    this,
                    (datePicker, year, month, day) -> {
                        selectedDate = LocalDate.of(year, month + 1, day);
                        dateButton.setText(
                                DATE.format(selectedDate)
                        );
                    },
                    selectedDate.getYear(),
                    selectedDate.getMonthValue() - 1,
                    selectedDate.getDayOfMonth()
            );

            picker.getDatePicker().setMaxDate(System.currentTimeMillis());
            picker.show();
        });

        findViewById(R.id.saveGoalButton).setOnClickListener(view -> {
            int value = readWeight(goalInput);

            if (value <= 0) {
                return;
            }

            if (write(() -> repository.saveGoal(value))) {
                goalWeight = value;
                renderRows();
            }
        });

        findViewById(R.id.addWeightButton).setOnClickListener(view -> {
            int value = readWeight(weightInput);

            if (value <= 0) {
                return;
            }

            if (write(() -> repository.save(selectedDate, value))) {
                weightInput.setText("");
                renderRows();
            }
        });

        findViewById(R.id.smsButton)
                .setOnClickListener(view -> showSms());

        findViewById(R.id.logoutButton)
                .setOnClickListener(view -> showLogin());

        renderRows();
    }

    private boolean write(Runnable action) {
        try {
            action.run();
            return true;
        } catch (android.database.SQLException e) {
            Toast.makeText(this, "Could not save this change. Try again.", Toast.LENGTH_LONG).show();
            return false;
        }
    }

    private int readWeight(EditText input) {
        try {
            return WeightService.parseWeight(input.getText().toString());
        } catch (IllegalArgumentException e) {
            input.setError(e.getMessage());
            input.requestFocus();
            return -1;
        }
    }

    // Display a date, weight, and delete control in every grid row.
    private void renderRows() {
        TableLayout table = findViewById(R.id.weightTable);

        if (table.getChildCount() > 1) {
            table.removeViews(1, table.getChildCount() - 1);
        }

        List<WeightService.Entry> entries = repository.history();
        TextView goal = findViewById(R.id.goalSummary);
        goal.setText(getString(R.string.goal_summary, WeightService.pounds(goalWeight)));
        TextView progress = findViewById(R.id.progressSummary);
        progress.setText(WeightService.summary(entries, goalWeight));

        for (WeightService.Entry entry : entries) {
            TableRow row = new TableRow(this);
            row.setBackgroundColor(Color.WHITE);

            TextView dateCell = createCell(DATE.format(entry.date));
            TextView weightCell = createCell(WeightService.pounds(entry.tenths));

            Button deleteButton = new Button(this);
            deleteButton.setText(R.string.delete);
            deleteButton.setTextSize(14);
            deleteButton.setAllCaps(false);
            deleteButton.setMinWidth(0);
            deleteButton.setMinimumWidth(0);
            deleteButton.setMinHeight(dp(48));
            deleteButton.setTextColor(Color.parseColor("#9C2929"));

            deleteButton.setContentDescription(getString(
                    R.string.delete_description,
                    DATE.format(entry.date)
            ));

            deleteButton.setLayoutParams(new TableRow.LayoutParams(
                    0,
                    TableRow.LayoutParams.WRAP_CONTENT,
                    1
            ));

            deleteButton.setOnClickListener(view ->
                    new AlertDialog.Builder(this)
                            .setTitle(R.string.delete_title)
                            .setMessage(getString(
                                    R.string.delete_message,
                                    DATE.format(entry.date)
                            ))
                            .setNegativeButton(R.string.cancel, null)
                            .setPositiveButton(
                                    R.string.delete,
                                    (dialog, which) -> {
                                        if (write(() -> repository.delete(entry.date))) renderRows();
                                    }
                            )
                            .show()
            );

            row.addView(dateCell);
            row.addView(weightCell);
            row.addView(deleteButton);
            table.addView(row);
        }
    }

    private TextView createCell(String text) {
        TextView cell = new TextView(this);
        cell.setText(text);
        cell.setTextSize(16);
        cell.setTextColor(Color.parseColor("#173D36"));
        cell.setPadding(dp(8), dp(12), dp(8), dp(12));

        cell.setLayoutParams(new TableRow.LayoutParams(
                0,
                TableRow.LayoutParams.WRAP_CONTENT,
                1
        ));

        return cell;
    }

    private void showSms() {
        openScreen(R.layout.activity_sms, "sms");

        EditText phoneInput = findViewById(R.id.phoneInput);
        phoneInput.setText(phoneNumber);

        findViewById(R.id.allowSmsButton).setOnClickListener(view -> {
            phoneNumber = phoneInput.getText().toString().trim();

            if (!supportsSms()) {
                updateSmsStatus();
                return;
            }

            if (checkSelfPermission(Manifest.permission.SEND_SMS)
                    == PackageManager.PERMISSION_GRANTED) {
                smsOptIn = true;
                updateSmsStatus();
            } else {
                requestPermissions(
                        new String[]{Manifest.permission.SEND_SMS},
                        SMS_REQUEST
                );
            }
        });

        findViewById(R.id.skipSmsButton).setOnClickListener(view -> {
            phoneNumber = phoneInput.getText().toString().trim();

            // Declining SMS does not block the weight-tracking screen.
            smsOptIn = false;
            showWeights();
        });

        findViewById(R.id.backButton).setOnClickListener(view -> {
            phoneNumber = phoneInput.getText().toString().trim();
            showWeights();
        });

        updateSmsStatus();
    }

    private boolean supportsSms() {
        return getPackageManager().hasSystemFeature(
                PackageManager.FEATURE_TELEPHONY
        );
    }

    private void updateSmsStatus() {
        if (!currentScreen.equals("sms")) {
            return;
        }

        TextView status = findViewById(R.id.smsStatus);
        Button allowButton = findViewById(R.id.allowSmsButton);

        boolean supported = supportsSms();
        allowButton.setEnabled(supported);

        if (!supported) {
            status.setText(R.string.sms_unavailable);
        } else if (smsOptIn
                && checkSelfPermission(Manifest.permission.SEND_SMS)
                == PackageManager.PERMISSION_GRANTED) {
            status.setText(R.string.sms_allowed);
        } else {
            status.setText(R.string.sms_off);
        }
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] grantResults) {

        super.onRequestPermissionsResult(
                requestCode, permissions, grantResults);

        if (requestCode == SMS_REQUEST) {
            smsOptIn = grantResults.length > 0
                    && grantResults[0]
                    == PackageManager.PERMISSION_GRANTED;

            updateSmsStatus();

            if (!smsOptIn && currentScreen.equals("sms")) {
                TextView status = findViewById(R.id.smsStatus);
                status.setText(R.string.sms_denied);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateSmsStatus();
    }

    @Override
    public void onBackPressed() {
        if (currentScreen.equals("sms")) {
            EditText phoneInput = findViewById(R.id.phoneInput);
            phoneNumber = phoneInput.getText().toString().trim();
            showWeights();
        } else if (currentScreen.equals("weights")) {
            showLogin();
        } else {
            super.onBackPressed();
        }
    }

    private int dp(int value) {
        return Math.round(
                value * getResources().getDisplayMetrics().density
        );
    }
}