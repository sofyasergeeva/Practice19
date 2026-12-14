package com.example.practice19;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ListView;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity {

    private final List<User> users = new ArrayList<>();
    private FrameLayout userPanel;
    private UserListAdapter userListAdapter;
    private TextView profilesStatus;
    private DatabaseReference profiles;
    private String selectedId;
    private User selectedUser;

    private final OnBackPressedCallback panelBack = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackPressed() {
            showProfile(null);
        }
    };

    private final ValueEventListener profilesListener = new ValueEventListener() {
        @Override
        public void onDataChange(@NonNull DataSnapshot snapshot) {
            users.clear();
            User selected = null;
            for (DataSnapshot profile : snapshot.getChildren()) {
                if (UserStaticInfo.ownsProfile(profile.getKey())) continue;
                User user = User.fromSnapshot(profile);
                if (user == null || user.getName().trim().isEmpty()) continue;
                users.add(user);
                if (user.getProfileId().equals(selectedId)) selected = user;
            }
            userListAdapter.notifyDataSetChanged();
            profilesStatus.setText(R.string.profiles_empty);
            profilesStatus.setVisibility(users.isEmpty() ? View.VISIBLE : View.GONE);
            showProfile(selected);
        }

        @Override
        public void onCancelled(@NonNull DatabaseError error) {
            users.clear();
            userListAdapter.notifyDataSetChanged();
            showProfile(null);
            profilesStatus.setText(R.string.profiles_load_error);
            profilesStatus.setVisibility(View.VISIBLE);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!UserStaticInfo.ownsProfile(UserStaticInfo.profileId)) {
            startActivity(new Intent(this, SignActivity.class));
            finish();
            return;
        }
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);

        ViewCompat.setOnApplyWindowInsetsListener(
                findViewById(android.R.id.content),
                (view, insets) -> {
                    Insets systemBars = insets.getInsets(
                            WindowInsetsCompat.Type.systemBars()
                    );

                    view.setPadding(
                            systemBars.left,
                            systemBars.top,
                            systemBars.right,
                            systemBars.bottom
                    );

                    return insets;
                }
        );

        userPanel = findViewById(R.id.userPanel);
        profilesStatus = findViewById(R.id.profilesStatus);
        getOnBackPressedDispatcher().addCallback(this, panelBack);
        if (savedInstanceState != null) selectedId = savedInstanceState.getString("selectedId");
        findViewById(R.id.myProfile).setOnClickListener(v -> openMyProfile());
        findViewById(R.id.signOut).setOnClickListener(v -> signOut());
        ListView listView = findViewById(R.id.listview);
        userListAdapter = new UserListAdapter();
        listView.setAdapter(userListAdapter);
        listView.setOnItemClickListener((parent, view, position, id) ->
                showProfile(userListAdapter.getItem(position)));
        profiles = FirebaseDatabase.getInstance(UserStaticInfo.DATABASE_URL)
                .getReference(UserStaticInfo.USERS_PROFILE_INFO);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (profiles != null) profiles.addValueEventListener(profilesListener);
    }

    @Override
    protected void onStop() {
        if (profiles != null) profiles.removeEventListener(profilesListener);
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("selectedId", selectedId);
    }

    private void openMyProfile() {
        String id = UserStaticInfo.profileId;
        if (!UserStaticInfo.ownsProfile(id)) return;
        startActivity(new Intent(this, UserActivity.class).putExtra(UserStaticInfo.PROFILE_ID, id));
    }

    private void signOut() {
        getSharedPreferences(Transform.APP_PREFERENCES, MODE_PRIVATE)
                .edit()
                .remove(UserStaticInfo.LOGIN)
                .remove(UserStaticInfo.PASSWORD)
                .apply();
        UserStaticInfo.profileId = null;
        startActivity(new Intent(this, SignActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
    }

    public void BackToList(View view) {
        showProfile(null);
    }

    private void showProfile(User user) {
        selectedUser = user;
        selectedId = user == null ? null : user.getProfileId();
        userPanel.setVisibility(user == null ? View.GONE : View.VISIBLE);
        panelBack.setEnabled(user != null);
        if (user == null) return;
        TextView nameView = userPanel.findViewById(R.id.NameTextView);
        TextView stateView = userPanel.findViewById(R.id.StateTextView);
        TextView ageView = userPanel.findViewById(R.id.AgeTextView);

        nameView.setText(user.getName());
        stateView.setText(user.getState());
        ageView.setText(user.getAge());
    }

    public void SendFile(View view) {
        User user = selectedUser;
        if (user == null || UserStaticInfo.ownsProfile(user.getProfileId())) return;
        startActivity(new Intent(this, FileChatActivity.class)
                .putExtra(FileChatActivity.RECIPIENT_ID, user.getProfileId())
                .putExtra(FileChatActivity.RECIPIENT_NAME, user.getName()));
    }

    private class UserListAdapter extends BaseAdapter {

        @Override
        public int getCount() {
            return users.size();
        }

        @Override
        public User getItem(int position) {
            return users.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View currentView, ViewGroup parent) {
            User currentUser = getItem(position);

            currentView = LayoutInflater.from(MainActivity.this).inflate(
                    R.layout.item_user,
                    parent,
                    false
            );

            TextView nameView = currentView.findViewById(R.id.NameTextView);
            TextView stateView = currentView.findViewById(R.id.StateTextView);
            FrameLayout stateRound = currentView.findViewById(R.id.StateRound);

            nameView.setText(currentUser.getName());
            stateView.setText(currentUser.getState());

            switch (currentUser.getStateSignal()) {
                case 0:
                    stateRound.setBackgroundResource(R.drawable.back_offline);
                    break;
                case 1:
                    stateRound.setBackgroundResource(R.drawable.back_online);
                    break;
                case 2:
                    stateRound.setBackgroundResource(R.drawable.back_departed);
                    break;
            }

            return currentView;
        }
    }
}
