package dev.myemu;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.zip.*;

public class MainActivity extends Activity {
    private static final int PICK = 1;
    private TextView out;
    private EditText args;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);
        root.setPadding(32, 32, 32, 32);

        button(root, "1) เลือกไฟล์ gsi13.zip", () -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, PICK);
        });

        args = new EditText(this);
        args.setText("grep libc.so /proc/self/maps");
        args.setSingleLine(true);
        root.addView(args);
        button(root, "2) รัน", this::run);

        out = new TextView(this);
        out.setTextIsSelectable(true);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(out);
        root.addView(scroll);
        setContentView(root);
    }

    private void button(LinearLayout parent, String text, Runnable action) {
        Button b = new Button(this);
        b.setText(text);
        b.setOnClickListener(v -> action.run());
        parent.addView(b);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request != PICK || result != RESULT_OK || data == null) return;
        try (ZipInputStream zip = new ZipInputStream(
                getContentResolver().openInputStream(data.getData()))) {
            fw().mkdirs();
            int count = 0;
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                if (e.isDirectory()) continue;
                // keep the file name only, so an entry cannot escape the folder
                File target = new File(fw(), new File(e.getName()).getName());
                Files.copy(zip, target.toPath(), StandardCopyOption.REPLACE_EXISTING);
                count++;
            }
            if (!new File(fw(), "linker64").setExecutable(true)) {
                out.setText("zip นี้ไม่มี linker64");
                return;
            }
            out.setText("ใส่ GSI แล้ว " + count + " ไฟล์");
        } catch (IOException e) {
            out.setText("เปิดไฟล์ไม่ได้: " + e);
        }
    }

    private File fw() {
        return new File(getFilesDir(), "fw");
    }

    private void run() {
        File linker = new File(fw(), "linker64");
        File toybox = new File(fw(), "toybox");
        if (!linker.exists() || !toybox.exists()) {
            out.setText("เลือก gsi13.zip ก่อน");
            return;
        }
        List<String> cmd = new ArrayList<>();
        // the GSI's own linker loads the GSI's toybox and libraries
        cmd.add(linker.getAbsolutePath());
        cmd.add(toybox.getAbsolutePath());
        String line = args.getText().toString().trim();
        if (!line.isEmpty()) cmd.addAll(Arrays.asList(line.split("\\s+")));
        out.setText("กำลังรัน...");
        new Thread(() -> {
            String text;
            try {
                File log = new File(getCacheDir(), "out.txt");
                ProcessBuilder builder = new ProcessBuilder(cmd);
                builder.environment().put("LD_LIBRARY_PATH", fw().getAbsolutePath());
                Process p = builder
                        .directory(getFilesDir())
                        .redirectErrorStream(true)
                        .redirectOutput(log)
                        .start();
                if (p.waitFor(10, TimeUnit.SECONDS)) {
                    text = "exit " + p.exitValue() + "\n";
                } else {
                    p.destroyForcibly();
                    text = "หมดเวลา 10 วิ\n";
                }
                byte[] bytes = Files.readAllBytes(log.toPath());
                text += new String(bytes, 0, Math.min(bytes.length, 20000));
            } catch (IOException | InterruptedException e) {
                text = "รันไม่ได้: " + e;
            }
            String shown = text;
            runOnUiThread(() -> out.setText(shown));
        }).start();
    }
}
