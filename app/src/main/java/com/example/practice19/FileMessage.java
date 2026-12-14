package com.example.practice19;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

final class FileMessage {
    static final long MAX_BYTES = 50L * 1024 * 1024;
    private static final String MIME = "[A-Za-z0-9!#$&^_.+-]+/[A-Za-z0-9!#$&^_.+-]+";

    final String senderId;
    final String receiverId;
    final String fileName;
    final long size;
    final String mimeType;
    final String objectPath;

    FileMessage(String senderId, String receiverId, String fileName,
                long size, String mimeType, String objectPath) {
        this.senderId = senderId;
        this.receiverId = receiverId;
        this.fileName = fileName;
        this.size = size;
        this.mimeType = mimeType;
        this.objectPath = objectPath;
    }

    static String dialogId(String first, String second) {
        String a = first.compareTo(second) < 0 ? first : second;
        String b = first.compareTo(second) < 0 ? second : first;
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            byte[] digest = sha.digest((a.length() + ":" + a + b).getBytes(StandardCharsets.UTF_8));
            StringBuilder id = new StringBuilder(64);
            for (byte value : digest) {
                id.append(Character.forDigit((value & 0xff) >>> 4, 16));
                id.append(Character.forDigit(value & 0xf, 16));
            }
            return id.toString();
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    static FileMessage read(Function<String, Object> field, String self, String recipient,
                            String expectedPath) {
        Object sender = field.apply("senderId");
        Object receiver = field.apply("receiverId");
        boolean outgoing = self.equals(sender) && recipient.equals(receiver);
        boolean incoming = recipient.equals(sender) && self.equals(receiver);
        Object name = field.apply("fileName");
        Object size = field.apply("size");
        Object mime = field.apply("mimeType");
        if ((!outgoing && !incoming)
                || !"file".equals(field.apply("type"))
                || !SupabaseStorage.BUCKET.equals(field.apply("bucket"))
                || !expectedPath.equals(field.apply("objectPath"))
                || !(name instanceof String) || ((String) name).isEmpty()
                || !(size instanceof Number) || ((Number) size).doubleValue() < 0
                || ((Number) size).doubleValue() > MAX_BYTES
                || ((Number) size).doubleValue() != ((Number) size).longValue()
                || !(mime instanceof String) || !((String) mime).matches(MIME)) {
            return null;
        }
        return new FileMessage((String) sender, (String) receiver, (String) name,
                ((Number) size).longValue(), (String) mime, expectedPath);
    }

    Map<String, Object> fields() {
        Map<String, Object> values = new HashMap<>();
        values.put("type", "file");
        values.put("senderId", senderId);
        values.put("receiverId", receiverId);
        values.put("fileName", fileName);
        values.put("size", size);
        values.put("mimeType", mimeType);
        values.put("bucket", SupabaseStorage.BUCKET);
        values.put("objectPath", objectPath);
        values.put("url", SupabaseStorage.authenticatedUrl(objectPath));
        return values;
    }

    static String safeMime(String mime) {
        return mime != null && mime.matches(MIME) ? mime : "application/octet-stream";
    }

    String localName() {
        String name = fileName.replaceAll("[\\\\/\\p{Cntrl}]", "_").trim();
        if (name.isEmpty() || name.equals(".") || name.equals("..")) return "file";
        int count = name.codePointCount(0, name.length());
        // Sixty code points occupy at most 240 UTF-8 bytes. Keep the extension at the end.
        return count <= 60 ? name : name.substring(name.offsetByCodePoints(0, count - 60));
    }
}
