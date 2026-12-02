package com.coviespark.meetpilot;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Patterns;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.IntentCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.FirebaseTooManyRequestsException;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.FirebaseAuthInvalidUserException;
import com.google.firebase.auth.FirebaseAuthUserCollisionException;
import com.google.firebase.auth.FirebaseAuthWeakPasswordException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.UserProfileChangeRequest;

/** Sign in, create an account, or reset a password, all on one screen. */
public class AuthActivity extends AppCompatActivity {

    /** The screen to open after signing in (for example a link that was shared to MeetPilot). */
    public static final String EXTRA_NEXT = "next";

    private enum Mode {LOGIN, SIGNUP, RESET}

    private Mode mode = Mode.LOGIN;
    private TextView title;
    private TextView subtitle;
    private TextView forgot;
    private TextView toggle;
    private TextInputLayout tilName;
    private TextInputLayout tilEmail;
    private TextInputLayout tilPassword;
    private TextInputEditText etName;
    private TextInputEditText etEmail;
    private TextInputEditText etPassword;
    private MaterialButton primary;
    private LinearProgressIndicator progress;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_auth);
        getWindow().setNavigationBarColor(ContextCompat.getColor(this, R.color.gradient_end));

        title = findViewById(R.id.auth_title);
        subtitle = findViewById(R.id.auth_subtitle);
        forgot = findViewById(R.id.btn_forgot);
        toggle = findViewById(R.id.btn_toggle);
        tilName = findViewById(R.id.til_name);
        tilEmail = findViewById(R.id.til_email);
        tilPassword = findViewById(R.id.til_password);
        etName = findViewById(R.id.et_name);
        etEmail = findViewById(R.id.et_email);
        etPassword = findViewById(R.id.et_password);
        primary = findViewById(R.id.btn_primary);
        progress = findViewById(R.id.progress);

        primary.setOnClickListener(v -> submit());
        forgot.setOnClickListener(v -> setMode(Mode.RESET));
        toggle.setOnClickListener(v -> setMode(mode == Mode.LOGIN ? Mode.SIGNUP : Mode.LOGIN));
        etPassword.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submit();
                return true;
            }
            return false;
        });
        etEmail.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_NEXT && mode == Mode.RESET) {
                submit();
                return true;
            }
            return false;
        });

        setMode(Mode.LOGIN);
    }

    private void setMode(Mode newMode) {
        mode = newMode;
        tilName.setError(null);
        tilEmail.setError(null);
        tilPassword.setError(null);
        tilName.setVisibility(mode == Mode.SIGNUP ? View.VISIBLE : View.GONE);
        tilPassword.setVisibility(mode == Mode.RESET ? View.GONE : View.VISIBLE);
        forgot.setVisibility(mode == Mode.LOGIN ? View.VISIBLE : View.GONE);
        switch (mode) {
            case SIGNUP:
                title.setText("Create your account");
                subtitle.setText("Join your classes and groups on MeetPilot.");
                primary.setText("Create account");
                toggle.setText("Already have an account? Sign in");
                break;
            case RESET:
                title.setText("Reset your password");
                subtitle.setText("Enter your email and we will send you a link to choose a new password.");
                primary.setText("Send reset link");
                toggle.setText("Back to sign in");
                break;
            default:
                title.setText("Welcome back");
                subtitle.setText("Sign in to see your meetings and groups.");
                primary.setText("Sign in");
                toggle.setText("New here? Create an account");
                break;
        }
    }

    private void submit() {
        tilName.setError(null);
        tilEmail.setError(null);
        tilPassword.setError(null);

        final String name = text(etName);
        final String email = text(etEmail);
        final String password = etPassword.getText() == null ? "" : etPassword.getText().toString();

        if (mode == Mode.SIGNUP && TextUtils.isEmpty(name)) {
            tilName.setError("Enter your name");
            return;
        }
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            tilEmail.setError("Enter a valid email address");
            return;
        }
        if (mode != Mode.RESET && password.length() < 6) {
            tilPassword.setError("Use at least 6 characters");
            return;
        }

        final FirebaseAuth auth = FirebaseAuth.getInstance();
        setBusy(true);
        if (mode == Mode.LOGIN) {
            auth.signInWithEmailAndPassword(email, password).addOnCompleteListener(task -> {
                if (task.isSuccessful()) {
                    goNext();
                } else {
                    fail(task.getException());
                }
            });
        } else if (mode == Mode.SIGNUP) {
            auth.createUserWithEmailAndPassword(email, password).addOnCompleteListener(task -> {
                if (!task.isSuccessful()) {
                    fail(task.getException());
                    return;
                }
                final FirebaseUser user = auth.getCurrentUser();
                if (user == null) {
                    goNext();
                    return;
                }
                UserProfileChangeRequest request = new UserProfileChangeRequest.Builder()
                        .setDisplayName(name).build();
                user.updateProfile(request).addOnCompleteListener(done -> {
                    user.sendEmailVerification();
                    goNext();
                });
            });
        } else {
            auth.sendPasswordResetEmail(email).addOnCompleteListener(task -> {
                setBusy(false);
                if (task.isSuccessful()) {
                    Toast.makeText(this, "Reset link sent to " + email + ". Check your inbox.",
                            Toast.LENGTH_LONG).show();
                    setMode(Mode.LOGIN);
                } else {
                    tilEmail.setError(friendly(task.getException()));
                }
            });
        }
    }

    private void fail(Exception e) {
        setBusy(false);
        String message = friendly(e);
        if (e instanceof FirebaseAuthUserCollisionException || e instanceof FirebaseAuthWeakPasswordException) {
            if (e instanceof FirebaseAuthUserCollisionException) {
                tilEmail.setError(message);
            } else {
                tilPassword.setError(message);
            }
        } else if (e instanceof FirebaseAuthInvalidCredentialsException
                || e instanceof FirebaseAuthInvalidUserException) {
            tilPassword.setError(message);
        } else {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        }
    }

    private void goNext() {
        Intent next = IntentCompat.getParcelableExtra(getIntent(), EXTRA_NEXT, Intent.class);
        if (next == null) {
            next = new Intent(this, MainActivity.class);
        }
        startActivity(next);
        finish();
    }

    private void setBusy(boolean busy) {
        primary.setEnabled(!busy);
        toggle.setEnabled(!busy);
        forgot.setEnabled(!busy);
        progress.setVisibility(busy ? View.VISIBLE : View.INVISIBLE);
    }

    private static String text(TextInputEditText field) {
        return field.getText() == null ? "" : field.getText().toString().trim();
    }

    private static String friendly(Exception e) {
        if (e instanceof FirebaseNetworkException) {
            return "No internet connection. Check your network and try again.";
        }
        // Weak password is a kind of invalid credentials, so it must be checked first.
        if (e instanceof FirebaseAuthWeakPasswordException) {
            return "Choose a stronger password (at least 6 characters).";
        }
        if (e instanceof FirebaseAuthUserCollisionException) {
            return "An account with this email already exists. Try signing in.";
        }
        if (e instanceof FirebaseAuthInvalidCredentialsException
                || e instanceof FirebaseAuthInvalidUserException) {
            return "Incorrect email or password.";
        }
        if (e instanceof FirebaseTooManyRequestsException) {
            return "Too many attempts. Please wait a moment and try again.";
        }
        return "Something went wrong. Please try again.";
    }
}
