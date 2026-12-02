package com.coviespark.meetpilot;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.View;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.splashscreen.SplashScreen;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.firebase.auth.FirebaseAuth;

/**
 * Hosts the four tabs (Meetings, Recordings, Groups, Settings) behind a bottom navigation bar.
 * Tabs are kept in memory and shown or hidden, so switching is instant and scroll positions stay.
 */
public class MainActivity extends AppCompatActivity {

    private static final String[] TAGS = {"meetings", "recordings", "groups", "settings"};
    private static final String STATE_TAB = "tab";
    private static final long MIN_SPLASH_MS = 500;

    private BottomNavigationView nav;
    private String currentTag = TAGS[0];

    private final ActivityResultLauncher<String> notificationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(),
                    granted -> askForExactAlarms());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SplashScreen splash = SplashScreen.installSplashScreen(this);
        super.onCreate(savedInstanceState);
        final long created = SystemClock.uptimeMillis();

        if (FirebaseAuth.getInstance().getCurrentUser() == null) {
            Intent auth = new Intent(this, AuthActivity.class);
            if (getIntent() != null && getIntent().getAction() != null
                    && !Intent.ACTION_MAIN.equals(getIntent().getAction())) {
                auth.putExtra(AuthActivity.EXTRA_NEXT, new Intent(getIntent()));
            }
            startActivity(auth);
            finish();
            return;
        }

        splash.setKeepOnScreenCondition(() -> SystemClock.uptimeMillis() - created < MIN_SPLASH_MS);
        splash.setOnExitAnimationListener(provider -> {
            View splashView = provider.getView();
            splashView.animate().alpha(0f).setDuration(250)
                    .withEndAction(provider::remove).start();
        });

        setContentView(R.layout.activity_main);

        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat controller =
                new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(false);
        controller.setAppearanceLightNavigationBars(!night);

        Repository.get(this).start();

        FragmentManager fm = getSupportFragmentManager();
        if (savedInstanceState == null) {
            Fragment meetings = new MeetingsFragment();
            Fragment recordings = new RecordingsFragment();
            Fragment groups = new GroupsFragment();
            Fragment settings = new SettingsFragment();
            fm.beginTransaction().setReorderingAllowed(true)
                    .add(R.id.fragment_container, meetings, TAGS[0])
                    .add(R.id.fragment_container, recordings, TAGS[1]).hide(recordings)
                    .add(R.id.fragment_container, groups, TAGS[2]).hide(groups)
                    .add(R.id.fragment_container, settings, TAGS[3]).hide(settings)
                    .commit();
        } else {
            currentTag = savedInstanceState.getString(STATE_TAB, TAGS[0]);
        }

        nav = findViewById(R.id.bottom_nav);
        nav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_meetings) {
                showTab(TAGS[0]);
            } else if (id == R.id.nav_recordings) {
                showTab(TAGS[1]);
            } else if (id == R.id.nav_groups) {
                showTab(TAGS[2]);
            } else if (id == R.id.nav_settings) {
                showTab(TAGS[3]);
            }
            return true;
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (!TAGS[0].equals(currentTag)) {
                    nav.setSelectedItemId(R.id.nav_meetings);
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });

        if (savedInstanceState == null) {
            askForPermissions();
            handleIntent(getIntent());
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_TAB, currentTag);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (nav != null) {
            Repository.get(this).start();
            handleIntent(intent);
        }
    }

    private void showTab(String tag) {
        if (tag.equals(currentTag)) {
            return;
        }
        FragmentManager fm = getSupportFragmentManager();
        FragmentTransaction tx = fm.beginTransaction().setReorderingAllowed(true)
                .setCustomAnimations(R.anim.fade_in, R.anim.fade_out);
        for (String t : TAGS) {
            Fragment f = fm.findFragmentByTag(t);
            if (f == null) {
                continue;
            }
            if (t.equals(tag)) {
                tx.show(f);
            } else {
                tx.hide(f);
            }
        }
        tx.commit();
        currentTag = tag;
    }

    /** A link shared from another app (WhatsApp, Chrome, Gmail...) arrives as ACTION_SEND. */
    private void handleIntent(Intent intent) {
        if (intent == null) {
            return;
        }
        if (Intent.ACTION_SEND.equals(intent.getAction()) && "text/plain".equals(intent.getType())) {
            String shared = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (shared == null) {
                return;
            }
            MeetLinkParser.Result result = MeetLinkParser.parse(shared);
            if (result == null) {
                Toast.makeText(this, "No Google Meet link found in that text.", Toast.LENGTH_SHORT).show();
                return;
            }
            nav.setSelectedItemId(R.id.nav_meetings);
            AddMeetingSheet.showSheet(getSupportFragmentManager(), result.link);
        } else if (intent.hasExtra(NotificationHelper.EXTRA_TAB)) {
            nav.setSelectedItemId(R.id.nav_meetings);
        }
    }

    // ---------------------------------------------------------------- permissions

    /** Asks for notification permission (Android 13+) and exact alarms (Android 12+). */
    private void askForPermissions() {
        if (Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
        } else {
            askForExactAlarms();
        }
    }

    private void askForExactAlarms() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && !ReminderScheduler.canUseExactAlarms(this)) {
            Toast.makeText(this, "Allow \"Alarms & reminders\" so reminders arrive on time.",
                    Toast.LENGTH_LONG).show();
            try {
                startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception ignored) {
            }
        }
    }
}
