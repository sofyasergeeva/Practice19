package com.example.practice19;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.DataSetObserver;
import android.net.Uri;
import android.view.View;
import android.widget.ListView;
import android.widget.TextView;

import androidx.core.content.FileProvider;
import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.google.firebase.database.FirebaseDatabase;

import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.pressBackUnconditionally;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.replaceText;
import static androidx.test.espresso.matcher.ViewMatchers.withContentDescription;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class FileExchangeInstrumentedTest {
    @BeforeClass
    public static void isolateDatabase() {
        FirebaseDatabase database = FirebaseDatabase.getInstance(UserStaticInfo.DATABASE_URL);
        // Keep fixture writes in the test process and away from the configured database.
        database.useEmulator("127.0.0.1", 9000);
        database.goOffline();
    }

    @Test
    public void logoutClearsTaskAndNextAccountIsUsedForAutoLogin() {
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        SharedPreferences preferences = instrumentation.getTargetContext()
                .getSharedPreferences(Transform.APP_PREFERENCES, Context.MODE_PRIVATE);
        String oldUser = UserStaticInfo.profileId;
        String oldLogin = preferences.getString(UserStaticInfo.LOGIN, null);
        String oldPassword = preferences.getString(UserStaticInfo.PASSWORD, null);
        String secondLogin = "local-second";
        String secondPassword = "local-second-password";
        String secondProfile = "local-second-profile";
        FirebaseDatabase.getInstance(UserStaticInfo.DATABASE_URL)
                .getReference(UserStaticInfo.USERS_SIGN_IN_INFO).child(secondLogin)
                .setValue(Map.of(UserStaticInfo.PASSWORD, secondPassword,
                        UserStaticInfo.PROFILE_ID, secondProfile));
        Transform.SaveUser(preferences, "local-first", "local-first-password");
        UserStaticInfo.profileId = "local-first-profile";
        try {
            Instrumentation.ActivityMonitor signScreen =
                    instrumentation.addMonitor(SignActivity.class.getName(), null, false);
            try (ActivityScenario<MainActivity> first = ActivityScenario.launch(MainActivity.class)) {
                first.onActivity(activity -> activity.findViewById(R.id.signOut).performClick());
                Activity sign = signScreen.waitForActivityWithTimeout(5000);
                assertNotNull(sign);
                assertTrue(sign.isTaskRoot());
                assertNull(UserStaticInfo.profileId);
                assertFalse(preferences.contains(UserStaticInfo.LOGIN));
                assertFalse(preferences.contains(UserStaticInfo.PASSWORD));
                pressBackUnconditionally();
                assertEquals(Lifecycle.State.DESTROYED, first.getState());
            } finally {
                instrumentation.removeMonitor(signScreen);
            }

            Instrumentation.ActivityMonitor mainScreen =
                    instrumentation.addMonitor(MainActivity.class.getName(), null, false);
            try (ActivityScenario<SignActivity> form = ActivityScenario.launch(SignActivity.class)) {
                onView(withId(R.id.LoginTextView)).perform(replaceText(secondLogin));
                onView(withId(R.id.PasswordTextView)).perform(replaceText(secondPassword));
                onView(withText(R.string.goSignIn)).perform(click());
                Activity main = mainScreen.waitForActivityWithTimeout(8000);
                assertNotNull(main);
                assertEquals(secondProfile, UserStaticInfo.profileId);
                assertEquals(secondLogin, preferences.getString(UserStaticInfo.LOGIN, null));
                assertEquals(secondPassword, preferences.getString(UserStaticInfo.PASSWORD, null));
                instrumentation.runOnMainSync(main::finish);
            } finally {
                instrumentation.removeMonitor(mainScreen);
            }

            UserStaticInfo.profileId = null;
            Instrumentation.ActivityMonitor autoLogin =
                    instrumentation.addMonitor(MainActivity.class.getName(), null, false);
            try (ActivityScenario<SignActivity> form = ActivityScenario.launch(SignActivity.class)) {
                Activity main = autoLogin.waitForActivityWithTimeout(8000);
                assertNotNull(main);
                assertEquals(secondProfile, UserStaticInfo.profileId);
                instrumentation.runOnMainSync(main::finish);
            } finally {
                instrumentation.removeMonitor(autoLogin);
            }
        } finally {
            UserStaticInfo.profileId = oldUser;
            preferences.edit().putString(UserStaticInfo.LOGIN, oldLogin)
                    .putString(UserStaticInfo.PASSWORD, oldPassword).apply();
        }
    }

    @Test
    public void selectsAnyFileAndHandlesCancellation() {
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        Context context = instrumentation.getTargetContext();
        String oldUser = UserStaticInfo.profileId;
        UserStaticInfo.profileId = "local-sender";
        AtomicReference<Intent> selection = new AtomicReference<>();
        Instrumentation.ActivityMonitor monitor = new Instrumentation.ActivityMonitor() {
            @Override
            public Instrumentation.ActivityResult onStartActivity(Intent intent) {
                if (!Intent.ACTION_GET_CONTENT.equals(intent.getAction())) return null;
                selection.set(intent);
                return new Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null);
            }
        };
        instrumentation.addMonitor(monitor);
        Intent launch = new Intent(context, FileChatActivity.class)
                .putExtra(FileChatActivity.RECIPIENT_ID, "local-recipient")
                .putExtra(FileChatActivity.RECIPIENT_NAME, "Получатель");
        try (ActivityScenario<FileChatActivity> scenario = ActivityScenario.launch(launch)) {
            scenario.onActivity(activity -> activity.findViewById(R.id.chooseChatFile).performClick());
            instrumentation.waitForIdleSync();
            Intent picker = selection.get();
            assertNotNull(picker);
            assertEquals("*/*", picker.getType());
            assertTrue(picker.hasCategory(Intent.CATEGORY_OPENABLE));
            scenario.onActivity(activity -> assertTrue(activity.findViewById(R.id.chooseChatFile).isEnabled()));
            scenario.onActivity(activity -> {
                activity.findViewById(R.id.fileChatBack).performClick();
                assertTrue(activity.isFinishing());
            });
        } finally {
            instrumentation.removeMonitor(monitor);
            UserStaticInfo.profileId = oldUser;
        }
    }

    @Test
    public void myProfileUsesCurrentIdAndEditorRejectsOtherId() {
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        Context context = instrumentation.getTargetContext();
        String oldUser = UserStaticInfo.profileId;
        UserStaticInfo.profileId = "local-owner";
        AtomicReference<Intent> opened = new AtomicReference<>();
        Instrumentation.ActivityMonitor monitor = new Instrumentation.ActivityMonitor() {
            @Override
            public Instrumentation.ActivityResult onStartActivity(Intent intent) {
                if (intent.getComponent() == null
                        || !UserActivity.class.getName().equals(intent.getComponent().getClassName())) {
                    return null;
                }
                opened.set(intent);
                return new Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null);
            }
        };
        instrumentation.addMonitor(monitor);
        try {
            try (ActivityScenario<MainActivity> main = ActivityScenario.launch(MainActivity.class)) {
                main.onActivity(activity -> activity.findViewById(R.id.myProfile).performClick());
            } finally {
                instrumentation.removeMonitor(monitor);
            }
            assertNotNull(opened.get());
            assertEquals("local-owner", opened.get().getStringExtra(UserStaticInfo.PROFILE_ID));

            Intent foreign = new Intent(context, UserActivity.class)
                    .putExtra(UserStaticInfo.PROFILE_ID, "another-profile");
            try (ActivityScenario<UserActivity> editor = ActivityScenario.launch(foreign)) {
                assertEquals(Lifecycle.State.DESTROYED, editor.getState());
            }
        } finally {
            UserStaticInfo.profileId = oldUser;
        }
    }

    @Test
    public void showsOnlyOtherProfilesAndOpensTheirFileDialog() throws InterruptedException {
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        FirebaseDatabase.getInstance(UserStaticInfo.DATABASE_URL)
                .getReference(UserStaticInfo.USERS_PROFILE_INFO)
                .setValue(Map.of(
                        "local-owner", Map.of("name", "Владелец", "age", 20, "state", ""),
                        "local-contact", Map.of("name", "Собеседник", "age", 21, "state", "На связи")));
        String oldUser = UserStaticInfo.profileId;
        UserStaticInfo.profileId = "local-owner";
        AtomicReference<Intent> opened = new AtomicReference<>();
        Instrumentation.ActivityMonitor monitor = new Instrumentation.ActivityMonitor() {
            @Override
            public Instrumentation.ActivityResult onStartActivity(Intent intent) {
                if (intent.getComponent() == null
                        || !FileChatActivity.class.getName().equals(intent.getComponent().getClassName())) {
                    return null;
                }
                opened.set(intent);
                return new Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null);
            }
        };
        instrumentation.addMonitor(monitor);
        try (ActivityScenario<MainActivity> main = ActivityScenario.launch(MainActivity.class)) {
            CountDownLatch loaded = new CountDownLatch(1);
            main.onActivity(activity -> {
                ListView list = activity.findViewById(R.id.listview);
                if (list.getCount() > 0) {
                    loaded.countDown();
                } else {
                    list.getAdapter().registerDataSetObserver(new DataSetObserver() {
                        @Override
                        public void onChanged() {
                            if (list.getCount() > 0) loaded.countDown();
                        }
                    });
                }
            });
            assertTrue(loaded.await(5, TimeUnit.SECONDS));
            main.onActivity(activity -> {
                ListView list = activity.findViewById(R.id.listview);
                assertEquals(1, list.getCount());
                list.performItemClick(list.getChildAt(0), 0, list.getItemIdAtPosition(0));
                View panel = activity.findViewById(R.id.userPanel);
                assertEquals(View.VISIBLE, panel.getVisibility());
                assertEquals("Собеседник", ((TextView) panel.findViewById(R.id.NameTextView)).getText().toString());
                panel.findViewById(R.id.sendProfileFile).performClick();
            });
            assertNotNull(opened.get());
            assertEquals("local-contact", opened.get().getStringExtra(FileChatActivity.RECIPIENT_ID));
            onView(withContentDescription(R.string.back)).perform(click());
            main.onActivity(activity ->
                    assertEquals(View.GONE, activity.findViewById(R.id.userPanel).getVisibility()));
        } finally {
            instrumentation.removeMonitor(monitor);
            UserStaticInfo.profileId = oldUser;
        }
    }

    @Test
    public void providesDownloadedFileAsReadableContentUri() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        File received = new File(context.getCacheDir(), "received");
        Files.createDirectories(received.toPath());
        File file = File.createTempFile("received-", ".bin", received);
        byte[] expected = {1, 2, 3};
        try {
            Files.write(file.toPath(), expected);
            Uri uri = FileProvider.getUriForFile(context, context.getPackageName() + ".files", file);
            assertEquals("content", uri.getScheme());
            try (InputStream input = context.getContentResolver().openInputStream(uri)) {
                assertNotNull(input);
                assertArrayEquals(expected, input.readAllBytes());
            }
        } finally {
            Files.deleteIfExists(file.toPath());
        }
    }
}
