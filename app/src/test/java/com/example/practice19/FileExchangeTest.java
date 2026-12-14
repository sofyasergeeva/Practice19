package com.example.practice19;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Map;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

public class FileExchangeTest {
    @Test
    public void preservesDialogIdAndExistingMessageFields() {
        String dialog = "2fea35dd58e6089ae3a2191de44b626cbef2d913bc9c139a40b284beb03ae614";
        assertEquals(dialog, FileMessage.dialogId("aa", "bc"));
        assertEquals(dialog, FileMessage.dialogId("bc", "aa"));
        String path = dialog + "/-LegacyMessage";
        FileMessage original = new FileMessage("aa", "bc", "Учебный документ.pdf",
                42, "application/pdf", path);
        Map<String, Object> values = original.fields();
        assertEquals("file", values.get("type"));
        assertEquals("chat-files", values.get("bucket"));
        assertEquals(BuildConfig.SUPABASE_URL + "/storage/v1/object/authenticated/chat-files/" + path,
                values.get("url"));
        FileMessage read = FileMessage.read(values::get, "bc", "aa", path);
        assertNotNull(read);
        assertEquals(original.fileName, read.fileName);
        assertEquals(original.size, read.size);
        assertEquals(original.mimeType, read.mimeType);
        assertNull(FileMessage.read(values::get, "x", "aa", path));
        assertNull(FileMessage.read(values::get, "bc", "aa", dialog + "/-OtherMessage"));
    }

    @Test
    public void limitsTransfersEvenWithoutContentLength() throws IOException {
        byte[] source = {1, 2, 3};
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        assertEquals(source.length, SupabaseStorage.copy(
                new ByteArrayInputStream(source), output, source.length));
        assertArrayEquals(source, output.toByteArray());
        assertThrows(IOException.class, () -> SupabaseStorage.copy(
                new ByteArrayInputStream(source), new ByteArrayOutputStream(), source.length - 1));
        assertEquals(50L * 1024 * 1024, FileMessage.MAX_BYTES);
    }
}
