package dev.myemu;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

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

        button(root, "1) ใช้ toybox ของเครื่องนี้ (ทดสอบ)", () -> {
            try (InputStream in = new FileInputStream("/system/bin/toybox")) {
                install(in);
            } catch (IOException e) {
                out.setText("ก๊อปไม่ได้: " + e);
            }
        });
        button(root, "หรือเลือก toybox จาก firmware", () -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, PICK);
        });

        args = new EditText(this);
        args.setText("uname -a");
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
        try (InputStream in = getContentResolver().openInputStream(data.getData())) {
            install(in);
        } catch (IOException e) {
            out.setText("เปิดไฟล์ไม่ได้: " + e);
        }
    }

    private File toybox() {
        return new File(getFilesDir(), "toybox");
    }

    private void install(InputStream in) throws IOException {
        Files.copy(in, toybox().toPath(), StandardCopyOption.REPLACE_EXISTING);
        if (!toybox().setExecutable(true)) throw new IOException("chmod ไม่ผ่าน");
        out.setText("ใส่ toybox แล้ว (" + toybox().length() + " bytes)");
    }

    private void run() {
        if (!toybox().exists()) {
            out.setText("ใส่ toybox ก่อน");
            return;
        }
        List<String> cmd = new ArrayList<>();
        cmd.add(toybox().getAbsolutePath());
        String line = args.getText().toString().trim();
        if (!line.isEmpty()) cmd.addAll(Arrays.asList(line.split("\\s+")));
        out.setText("กำลังรัน...");
        new Thread(() -> {
            String text;
            try {
                File log = new File(getCacheDir(), "out.txt");
                Process p = new ProcessBuilder(cmd)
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
