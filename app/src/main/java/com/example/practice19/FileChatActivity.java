package com.example.practice19;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ServerValue;
import com.google.firebase.database.ValueEventListener;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class FileChatActivity extends AppCompatActivity {
    static final String RECIPIENT_ID = "recipientId";
    static final String RECIPIENT_NAME = "recipientName";

    private final ExecutorService files = Executors.newSingleThreadExecutor();
    private final List<FileMessage> messages = new ArrayList<>();
    private ArrayAdapter<FileMessage> adapter;
    private String sender;
    private String recipient;
    private String dialogId;
    private DatabaseReference dialog;
    private SharedPreferences pendingUpload;
    private String pendingId;
    private FileMessage pending;
    private Button choose;
    private boolean busy;

    private final OnBackPressedCallback transferBack = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackPressed() {
            Toast.makeText(FileChatActivity.this, choose.getText(), Toast.LENGTH_SHORT).show();
        }
    };

    private final ActivityResultLauncher<Intent> picker = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                Intent data = result.getData();
                if (result.getResultCode() == RESULT_OK && data != null && data.getData() != null
                        && dialog != null && !busy && pending == null) {
                    upload(data.getData());
                }
            });

    private final ValueEventListener messageListener = new ValueEventListener() {
        @Override
        public void onDataChange(@NonNull DataSnapshot snapshot) {
            messages.clear();
            for (DataSnapshot row : snapshot.getChildren()) {
                String key = row.getKey();
                if (key == null || !key.matches("[A-Za-z0-9_-]+")) continue;
                FileMessage message = FileMessage.read(field -> row.child(field).getValue(),
                        sender, recipient, dialogId + "/" + key);
                if (message != null) messages.add(message);
            }
            adapter.notifyDataSetChanged();
        }

        @Override
        public void onCancelled(@NonNull DatabaseError error) {
            ((TextView) findViewById(R.id.emptyFiles)).setText(R.string.file_list_error);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        sender = UserStaticInfo.profileId;
        recipient = getIntent().getStringExtra(RECIPIENT_ID);
        if (sender == null || sender.isEmpty() || recipient == null
                || recipient.isEmpty() || sender.equals(recipient)) {
            finish();
            return;
        }
        dialogId = FileMessage.dialogId(sender, recipient);
        dialog = FirebaseDatabase.getInstance(UserStaticInfo.DATABASE_URL)
                .getReference("FileMessages").child(dialogId);
        pendingUpload = getSharedPreferences("file_" + dialogId + "_"
                + FileMessage.dialogId(sender, sender), MODE_PRIVATE);
        readPending();

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_file_chat);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content), (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        ((TextView) findViewById(R.id.fileChatTitle)).setText(
                getString(R.string.file_chat_title, getIntent().getStringExtra(RECIPIENT_NAME)));
        getOnBackPressedDispatcher().addCallback(this, transferBack);
        findViewById(R.id.fileChatBack).setOnClickListener(v -> {
            if (transferBack.isEnabled()) transferBack.handleOnBackPressed();
            else finish();
        });

        choose = findViewById(R.id.chooseChatFile);
        idle();
        choose.setOnClickListener(v -> {
            if (pending == null) pickFile();
            else publish();
        });

        ListView list = findViewById(R.id.chatFiles);
        adapter = new ArrayAdapter<FileMessage>(this, android.R.layout.simple_list_item_1, messages) {
            @NonNull
            @Override
            public View getView(int position, View view, @NonNull ViewGroup parent) {
                TextView row = (TextView) super.getView(position, view, parent);
                row.setText(messages.get(position).fileName);
                row.setCompoundDrawablePadding(Math.round(12 * getResources().getDisplayMetrics().density));
                row.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_file, 0, 0, 0);
                return row;
            }
        };
        list.setAdapter(adapter);
        list.setEmptyView(findViewById(R.id.emptyFiles));
        list.setOnItemClickListener((parent, view, position, id) -> {
            if (!busy) download(messages.get(position));
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (dialog != null) dialog.addValueEventListener(messageListener);
    }

    @Override
    protected void onStop() {
        if (dialog != null) dialog.removeEventListener(messageListener);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        files.shutdown();
        super.onDestroy();
    }

    private void pickFile() {
        try {
            picker.launch(new Intent(Intent.ACTION_GET_CONTENT).setType("*/*")
                    .addCategory(Intent.CATEGORY_OPENABLE));
        } catch (ActivityNotFoundException error) {
            Toast.makeText(this, R.string.file_no_picker, Toast.LENGTH_LONG).show();
        }
    }

    private void upload(Uri uri) {
        setBusy(R.string.file_uploading, true);
        files.execute(() -> {
            File source = null;
            try {
                String fileName = displayName(uri);
                String mime = FileMessage.safeMime(getContentResolver().getType(uri));
                source = File.createTempFile("outgoing-", null, getCacheDir());
                long size;
                try (InputStream input = getContentResolver().openInputStream(uri);
                     OutputStream output = new FileOutputStream(source)) {
                    if (input == null) throw new IOException("Файл недоступен");
                    size = SupabaseStorage.copy(input, output, FileMessage.MAX_BYTES);
                }
                String key = dialog.push().getKey();
                if (key == null) throw new IOException("Не удалось создать ID сообщения");
                FileMessage message = new FileMessage(sender, recipient, fileName, size,
                        mime, dialogId + "/" + key);
                SupabaseStorage.upload(source, message);
                pendingUpload.edit().putString("id", key)
                        .putString("message", new JSONObject(message.fields()).toString()).commit();
                onScreen(() -> {
                    pendingId = key;
                    pending = message;
                    publish();
                });
            } catch (IOException | JSONException | SecurityException error) {
                transferError(error);
            } finally {
                if (source != null) source.delete();
            }
        });
    }

    private String displayName(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                String name = column >= 0 ? cursor.getString(column) : null;
                if (name != null && !name.trim().isEmpty()) return name;
            }
        }
        return "file";
    }

    private void readPending() {
        String key = pendingUpload.getString("id", null);
        String data = pendingUpload.getString("message", null);
        if (key == null || data == null || !key.matches("[A-Za-z0-9_-]+")) return;
        try {
            JSONObject row = new JSONObject(data);
            FileMessage message = FileMessage.read(row::opt, sender, recipient, dialogId + "/" + key);
            if (message != null && sender.equals(message.senderId)) {
                pendingId = key;
                pending = message;
            }
        } catch (JSONException ignored) {
            // An unreadable record is not sent.
        }
    }

    private void publish() {
        setBusy(R.string.file_sending, false);
        String key = pendingId;
        Map<String, Object> values = pending.fields();
        values.put("timestamp", ServerValue.TIMESTAMP);
        dialog.child(key).setValue(values).addOnCompleteListener(result -> {
            if (result.isSuccessful() && key.equals(pendingUpload.getString("id", null))) {
                pendingUpload.edit().clear().apply();
            }
            onScreen(() -> {
                if (result.isSuccessful()) {
                    pending = null;
                    pendingId = null;
                } else {
                    Toast.makeText(this, R.string.file_send_error, Toast.LENGTH_LONG).show();
                }
                idle();
            });
        });
    }

    private void download(FileMessage message) {
        setBusy(R.string.file_downloading, true);
        files.execute(() -> {
            File folder = new File(getCacheDir(), "received/" + UUID.randomUUID());
            File local = new File(folder, message.localName());
            try {
                if (!folder.mkdirs()) throw new IOException("Не удалось создать папку для файла");
                SupabaseStorage.download(message, local);
                onScreen(() -> open(message, local));
            } catch (IOException | JSONException error) {
                local.delete();
                folder.delete();
                transferError(error);
            }
        });
    }

    private void open(FileMessage message, File local) {
        idle();
        Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".files", local);
        try {
            startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri, message.mimeType)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (ActivityNotFoundException error) {
            Toast.makeText(this, R.string.file_no_viewer, Toast.LENGTH_LONG).show();
        }
    }

    private void idle() {
        busy = false;
        transferBack.setEnabled(false);
        choose.setEnabled(true);
        choose.setText(pending == null ? R.string.file_choose : R.string.file_retry);
    }

    private void setBusy(int label, boolean transferring) {
        busy = true;
        transferBack.setEnabled(transferring);
        choose.setEnabled(false);
        choose.setText(label);
    }

    private void transferError(Exception error) {
        onScreen(() -> {
            idle();
            Toast.makeText(this, getString(R.string.file_error, error.getLocalizedMessage()),
                    Toast.LENGTH_LONG).show();
        });
    }

    private void onScreen(Runnable action) {
        runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed()) action.run();
        });
    }
}
