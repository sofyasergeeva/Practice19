package com.example.practice19;

import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;

import java.util.HashMap;
import java.util.Map;

public class UserActivity extends AppCompatActivity {

    private User activeUser;
    private DatabaseReference profile;
    private EditText nameView;
    private EditText stateView;
    private EditText ageView;
    private Button saveButton;
    private boolean saving;
    private boolean restoreDraft;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String id = getIntent().getStringExtra(UserStaticInfo.PROFILE_ID);
        if (!UserStaticInfo.ownsProfile(id)) {
            finish();
            return;
        }
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_user);

        nameView = findViewById(R.id.NameTextView);
        stateView = findViewById(R.id.StateTextView);
        ageView = findViewById(R.id.AgeTextView);
        saveButton = findViewById(R.id.saveProfile);
        restoreDraft = savedInstanceState != null && savedInstanceState.getBoolean("profileLoaded");
        setEditingEnabled(false);

        ViewCompat.setOnApplyWindowInsetsListener(
                findViewById(android.R.id.content),
                (view, insets) -> {
                    Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                    view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                    return insets;
                });

        profile = FirebaseDatabase.getInstance(UserStaticInfo.DATABASE_URL)
                .getReference(UserStaticInfo.USERS_PROFILE_INFO).child(id);
        profile.get().addOnCompleteListener(result -> {
            if (isFinishing() || isDestroyed()) return;
            if (!UserStaticInfo.ownsProfile(id)) {
                finish();
                return;
            }
            if (result.isSuccessful()) activeUser = User.fromSnapshot(result.getResult());
            if (activeUser == null) {
                Toast.makeText(this, R.string.profile_load_error, Toast.LENGTH_LONG).show();
                return;
            }
            if (!restoreDraft) {
                nameView.setText(activeUser.getName());
                stateView.setText(activeUser.getState());
                ageView.setText(activeUser.getAge());
            }
            setEditingEnabled(true);
        });
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("profileLoaded", activeUser != null || restoreDraft);
    }

    public void Back(View view) {
        getOnBackPressedDispatcher().onBackPressed();
    }

    public void Save(View view) {
        if (saving || activeUser == null || !UserStaticInfo.ownsProfile(activeUser.getProfileId())
                || !UserStaticInfo.ownsProfile(profile.getKey())) return;
        String name = nameView.getText().toString().trim();
        if (name.isEmpty()) {
            nameView.setError(getString(R.string.profile_name_required));
            return;
        }
        int age = Transform.parseIntOrDefault(ageView.getText().toString().trim(), -1);
        if (age < 0) {
            ageView.setError(getString(R.string.profile_age_invalid));
            return;
        }
        Map<String, Object> fields = new HashMap<>();
        fields.put(UserStaticInfo.NAME, name);
        fields.put(UserStaticInfo.STATE, stateView.getText().toString());
        fields.put(UserStaticInfo.AGE, age);
        saving = true;
        setEditingEnabled(false);
        profile.updateChildren(fields).addOnCompleteListener(result -> {
            if (isFinishing() || isDestroyed()) return;
            if (result.isSuccessful() || !UserStaticInfo.ownsProfile(profile.getKey())) {
                finish();
            } else {
                saving = false;
                setEditingEnabled(true);
                Toast.makeText(this, R.string.profile_save_error, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void setEditingEnabled(boolean enabled) {
        nameView.setEnabled(enabled);
        stateView.setEnabled(enabled);
        ageView.setEnabled(enabled);
        saveButton.setEnabled(enabled);
    }
}
