package com.example.practice19;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

final class SupabaseStorage {
    static final String BUCKET = "chat-files";
    private static final String OBJECTS = BuildConfig.SUPABASE_URL + "/storage/v1/object/";
    private static String accessToken;
    private static String refreshToken;
    private static long expiresAt;

    static String authenticatedUrl(String path) {
        if (!path.matches("[0-9a-f]{64}/[A-Za-z0-9_-]+")) {
            throw new IllegalArgumentException("Некорректный путь к файлу");
        }
        return OBJECTS + "authenticated/" + BUCKET + "/" + path;
    }

    private static HttpURLConnection connect(URL url, String method) throws IOException {
        if (!"https".equals(url.getProtocol()) || BuildConfig.SUPABASE_PUBLISHABLE_KEY.isEmpty()) {
            throw new IOException("Проверьте параметры Supabase в local.properties");
        }
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setRequestMethod(method);
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(60000);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY);
        return connection;
    }

    private static synchronized String token() throws IOException, JSONException {
        if (accessToken != null && System.currentTimeMillis() < expiresAt) return accessToken;
        for (int attempt = 0; attempt < 2; attempt++) {
            boolean refresh = refreshToken != null;
            String endpoint = refresh ? "/auth/v1/token?grant_type=refresh_token" : "/auth/v1/signup";
            JSONObject data = new JSONObject();
            if (refresh) data.put("refresh_token", refreshToken);
            byte[] bytes = data.toString().getBytes(StandardCharsets.UTF_8);
            HttpURLConnection connection = connect(new URL(BuildConfig.SUPABASE_URL + endpoint), "POST");
            try {
                connection.setRequestProperty("Content-Type", "application/json");
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream output = connection.getOutputStream()) {
                    output.write(bytes);
                }
                int status = connection.getResponseCode();
                if (refresh && (status == 400 || status == 401 || status == 403)) {
                    refreshToken = null;
                    continue;
                }
                checkStatus(status);
                ByteArrayOutputStream response = new ByteArrayOutputStream();
                try (InputStream input = connection.getInputStream()) {
                    copy(input, response, 64 * 1024);
                }
                JSONObject session = new JSONObject(response.toString("UTF-8"));
                accessToken = session.getString("access_token");
                refreshToken = session.getString("refresh_token");
                expiresAt = System.currentTimeMillis()
                        + Math.max(0, session.getLong("expires_in") - 30) * 1000;
                return accessToken;
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("Не удалось открыть сессию Supabase");
    }

    static void upload(File file, FileMessage message) throws IOException, JSONException {
        authenticatedUrl(message.objectPath);
        String token = token();
        HttpURLConnection connection = connect(new URL(
                OBJECTS + BUCKET + "/" + message.objectPath), "POST");
        try {
            connection.setRequestProperty("Authorization", "Bearer " + token);
            connection.setRequestProperty("Content-Type", message.mimeType);
            connection.setRequestProperty("x-upsert", "false");
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(message.size);
            try (InputStream input = new FileInputStream(file);
                 OutputStream output = connection.getOutputStream()) {
                copy(input, output, FileMessage.MAX_BYTES);
            }
            checkStorageStatus(connection.getResponseCode(), token);
        } finally {
            connection.disconnect();
        }
    }

    static void download(FileMessage message, File file) throws IOException, JSONException {
        String token = token();
        HttpURLConnection connection = connect(new URL(authenticatedUrl(message.objectPath)), "GET");
        try {
            connection.setRequestProperty("Authorization", "Bearer " + token);
            checkStorageStatus(connection.getResponseCode(), token);
            try (InputStream input = connection.getInputStream();
                 OutputStream output = new FileOutputStream(file)) {
                if (copy(input, output, message.size) != message.size) {
                    throw new IOException("Скачанный файл неполный");
                }
            }
        } finally {
            connection.disconnect();
        }
    }

    private static synchronized void checkStorageStatus(int status, String token) throws IOException {
        if (status == 401 && token.equals(accessToken)) expiresAt = 0;
        checkStatus(status);
    }

    private static void checkStatus(int status) throws IOException {
        if (status < 200 || status >= 300) throw new IOException("Supabase HTTP " + status);
    }

    static long copy(InputStream input, OutputStream output, long limit) throws IOException {
        byte[] buffer = new byte[32 * 1024];
        long total = 0;
        int count;
        while ((count = input.read(buffer)) != -1) {
            if (total + count > limit) throw new IOException("Превышен допустимый размер файла");
            output.write(buffer, 0, count);
            total += count;
        }
        return total;
    }
}
