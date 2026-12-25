package com.workbuddy.pastereader;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.os.Bundle;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.text.Editable;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {
    private static class Part {
        final String text;
        final int start;
        final int end;
        Part(String text, int start, int end) {
            this.text = text;
            this.start = start;
            this.end = end;
        }
    }

    private TextToSpeech tts;
    private boolean ttsReady = false;
    private boolean speaking = false;
    private String lastUtterance = "";
    private List<Part> currentParts = new ArrayList<>();
    private BackgroundColorSpan highlightSpan;

    private EditText input;
    private Button btnSpeak;
    private TextView status;
    private TextView nowPlaying;
    private TextView speedLabel;
    private SeekBar speedBar;
    private CheckBox autoSpeak;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        initTts();
        prefillFromClipboard();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(20));
        root.setBackgroundColor(0xFFF7F8FA);

        TextView title = new TextView(this);
        title.setText("粘贴朗读");
        title.setTextSize(22);
        title.setTextColor(0xFF1A1D24);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        root.addView(title);

        status = new TextView(this);
        status.setTextSize(13);
        status.setTextColor(0xFF6B7280);
        status.setPadding(0, dp(6), 0, dp(14));
        root.addView(status);

        input = new EditText(this);
        input.setHint("在这里粘贴或输入要朗读的文字");
        input.setTextSize(17);
        input.setTextColor(0xFF1A1D24);
        input.setHintTextColor(0xFF9CA3AF);
        input.setBackgroundColor(0xFFFFFFFF);
        input.setPadding(dp(16), dp(14), dp(16), dp(14));
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setMinLines(7);
        LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        root.addView(input, inputParams);

        LinearLayout nowRow = new LinearLayout(this);
        nowRow.setOrientation(LinearLayout.HORIZONTAL);
        nowRow.setBackgroundColor(0xFFE8F0FE);
        nowRow.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams nowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nowParams.topMargin = dp(10);

        TextView nowLabel = new TextView(this);
        nowLabel.setText("正在朗读");
        nowLabel.setTextSize(13);
        nowLabel.setTextColor(0xFF2F6FED);
        nowLabel.setTypeface(null, android.graphics.Typeface.BOLD);
        nowRow.addView(nowLabel);

        nowPlaying = new TextView(this);
        nowPlaying.setText("—");
        nowPlaying.setTextSize(14);
        nowPlaying.setTextColor(0xFF1A1D24);
        nowPlaying.setMaxLines(2);
        nowPlaying.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nowTextParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nowTextParams.leftMargin = dp(10);
        nowRow.addView(nowPlaying, nowTextParams);
        root.addView(nowRow, nowParams);

        autoSpeak = new CheckBox(this);
        autoSpeak.setText("粘贴后自动朗读");
        autoSpeak.setChecked(true);
        autoSpeak.setTextSize(14);
        autoSpeak.setTextColor(0xFF4B5563);
        root.addView(autoSpeak, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setPadding(0, dp(8), 0, dp(8));

        btnSpeak = button("朗读", 0xFF2F6FED);
        Button btnStop = button("停止", 0xFF6B7280);
        Button btnPaste = button("粘贴", 0xFF374151);
        Button btnClear = button("清空", 0xFF9CA3AF);

        row1.addView(btnSpeak, rowParams());
        row1.addView(btnStop, rowParams());
        row1.addView(btnPaste, rowParams());
        row1.addView(btnClear, rowParams());
        root.addView(row1, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout speedRow = new LinearLayout(this);
        speedRow.setOrientation(LinearLayout.HORIZONTAL);
        speedRow.setGravity(Gravity.CENTER_VERTICAL);
        speedRow.setPadding(0, dp(4), 0, 0);

        TextView speedTitle = new TextView(this);
        speedTitle.setText("语速");
        speedTitle.setTextSize(14);
        speedTitle.setTextColor(0xFF4B5563);
        speedRow.addView(speedTitle);

        speedBar = new SeekBar(this);
        speedBar.setMax(20);
        speedBar.setProgress(10);
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        barParams.leftMargin = dp(12);
        speedRow.addView(speedBar, barParams);

        speedLabel = new TextView(this);
        speedLabel.setText("1.0x");
        speedLabel.setTextSize(14);
        speedLabel.setTextColor(0xFF374151);
        speedLabel.setPadding(dp(10), 0, 0, 0);
        speedRow.addView(speedLabel);

        root.addView(speedRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView footer = new TextView(this);
        footer.setText("使用手机自带中文语音引擎，无需下载模型");
        footer.setTextSize(12);
        footer.setTextColor(0xFF9CA3AF);
        footer.setPadding(0, dp(16), 0, 0);
        root.addView(footer);

        setContentView(root);

        btnSpeak.setOnClickListener(v -> speakInput());
        btnStop.setOnClickListener(v -> stopSpeaking());
        btnPaste.setOnClickListener(v -> pasteAndMaybeSpeak());
        btnClear.setOnClickListener(v -> {
            stopSpeaking();
            clearHighlight();
            input.setText("");
            nowPlaying.setText("—");
        });
        speedBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                float rate = Math.max(0.5f, progress / 10f);
                speedLabel.setText(String.format(Locale.US, "%.1fx", rate));
                if (ttsReady && tts != null) {
                    tts.setSpeechRate(rate);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });
    }

    private Button button(String text, int color) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(15);
        b.setBackgroundColor(color);
        b.setTextColor(0xFFFFFFFF);
        b.setAllCaps(false);
        b.setPadding(dp(4), dp(10), dp(4), dp(10));
        return b;
    }

    private LinearLayout.LayoutParams rowParams() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        p.rightMargin = dp(8);
        return p;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void initTts() {
        status.setText("正在连接系统语音引擎…");
        tts = new TextToSpeech(this, initStatus -> {
            android.util.Log.i("PasteReader", "TTS init status=" + initStatus
                    + " defaultEngine=" + Settings.Secure.getString(getContentResolver(), "tts_default_synth"));
            if (initStatus != TextToSpeech.SUCCESS) {
                ttsReady = false;
                status.setText("语音引擎初始化失败 (" + initStatus + ")，可点「朗读」重试，或检查系统文字转语音设置");
                return;
            }
            ttsReady = true;
            pickChineseVoice();
            tts.setSpeechRate(Math.max(0.5f, speedBar.getProgress() / 10f));
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String utteranceId) {
                    int idx = partIndex(utteranceId);
                    runOnUiThread(() -> {
                        speaking = true;
                        if (idx >= 0 && idx < currentParts.size()) {
                            nowPlaying.setText(currentParts.get(idx).text);
                            highlightPart(idx);
                        }
                    });
                }
                @Override public void onDone(String utteranceId) {
                    if (utteranceId.equals(lastUtterance)) {
                        runOnUiThread(() -> {
                            speaking = false;
                            nowPlaying.setText("朗读完毕");
                            clearHighlight();
                        });
                    }
                }
                @Override public void onError(String utteranceId) {
                    if (utteranceId.equals(lastUtterance)) {
                        runOnUiThread(() -> {
                            speaking = false;
                            nowPlaying.setText("朗读出错");
                            clearHighlight();
                        });
                    }
                }
            });
            runOnUiThread(this::refreshEngineStatus);
        });
    }

    private static int partIndex(String utteranceId) {
        if (utteranceId == null || !utteranceId.startsWith("part_")) return -1;
        try {
            return Integer.parseInt(utteranceId.substring(5));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void highlightPart(int idx) {
        clearHighlight();
        if (idx < 0 || idx >= currentParts.size()) return;
        Part p = currentParts.get(idx);
        Editable e = input.getText();
        if (p.start < 0 || p.end > e.length() || p.start >= p.end) return;
        highlightSpan = new BackgroundColorSpan(0xFFCFE0FF);
        e.setSpan(highlightSpan, p.start, p.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private void clearHighlight() {
        if (highlightSpan != null) {
            Editable e = input.getText();
            e.removeSpan(highlightSpan);
            highlightSpan = null;
        }
    }

    private void pickChineseVoice() {
        try {
            Set<Voice> voices = tts.getVoices();
            if (voices != null) {
                for (Voice v : voices) {
                    Locale loc = v.getLocale();
                    if (loc != null && "zh".equals(loc.getLanguage().toLowerCase(Locale.ROOT))
                            && !v.isNetworkConnectionRequired()
                            && !v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) {
                        tts.setVoice(v);
                        return;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        tts.setLanguage(Locale.CHINA);
    }

    private void refreshEngineStatus() {
        String engine = Settings.Secure.getString(getContentResolver(), "tts_default_synth");
        String name = engine;
        if (engine != null) {
            try {
                PackageManager pm = getPackageManager();
                ApplicationInfo info = pm.getApplicationInfo(engine, 0);
                name = pm.getApplicationLabel(info).toString();
            } catch (Exception ignored) {
            }
        }
        status.setText("系统语音引擎：" + (name == null ? "默认" : name) + " · 就绪");
    }

    private void prefillFromClipboard() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) return;
            ClipData clip = cm.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return;
            CharSequence text = clip.getItemAt(0).getText();
            if (text != null && text.length() > 0 && text.length() < 20000) {
                input.setText(text.toString());
            }
        } catch (Exception ignored) {
        }
    }

    private void pasteAndMaybeSpeak() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) {
                Toast.makeText(this, "剪贴板里没有文字", Toast.LENGTH_SHORT).show();
                return;
            }
            ClipData clip = cm.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) {
                Toast.makeText(this, "剪贴板里没有文字", Toast.LENGTH_SHORT).show();
                return;
            }
            CharSequence text = clip.getItemAt(0).getText();
            if (text == null || text.length() == 0) {
                Toast.makeText(this, "剪贴板里没有文字", Toast.LENGTH_SHORT).show();
                return;
            }
            stopSpeaking();
            clearHighlight();
            input.setText(text.toString());
            input.setSelection(text.length());
            if (autoSpeak.isChecked()) {
                speakInput();
            } else {
                nowPlaying.setText("—");
            }
        } catch (Exception e) {
            Toast.makeText(this, "读取剪贴板失败：" + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void speakInput() {
        if (!ttsReady || tts == null) {
            if (tts == null) {
                initTts();
                Toast.makeText(this, "正在重新连接语音引擎，请稍后再点朗读", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "语音引擎还在初始化，请稍等一下", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        String raw = input.getText().toString();
        if (raw.trim().isEmpty()) {
            Toast.makeText(this, "先粘贴或输入文字", Toast.LENGTH_SHORT).show();
            return;
        }
        stopSpeaking();
        clearHighlight();
        currentParts = splitText(raw);
        if (currentParts.isEmpty()) return;
        Bundle params = new Bundle();
        params.putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC);
        for (int i = 0; i < currentParts.size(); i++) {
            String id = "part_" + i;
            lastUtterance = id;
            int queue = (i == 0) ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD;
            tts.speak(currentParts.get(i).text, queue, params, id);
        }
        nowPlaying.setText(currentParts.get(0).text);
        highlightPart(0);
        speaking = true;
    }

    private void stopSpeaking() {
        lastUtterance = "";
        if (tts != null) {
            tts.stop();
        }
        speaking = false;
    }

    private static List<Part> splitText(String text) {
        List<Part> out = new ArrayList<>();
        int segStart = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            boolean boundary = c == '\n' || c == '。' || c == '！' || c == '？' || c == '；'
                    || c == '.' || c == '!' || c == '?' || c == ';' || c == '，' || c == ',';
            if ((boundary && (i + 1 - segStart) >= 16) || (i + 1 - segStart) >= 180) {
                addPart(out, text, segStart, i + 1);
                segStart = i + 1;
            }
        }
        if (segStart < text.length()) {
            addPart(out, text, segStart, text.length());
        }
        return out;
    }

    private static void addPart(List<Part> out, String text, int start, int end) {
        int a = start;
        int b = end;
        while (a < b && Character.isWhitespace(text.charAt(a))) a++;
        while (b > a && Character.isWhitespace(text.charAt(b - 1))) b--;
        if (b > a) {
            out.add(new Part(text.substring(a, b), a, b));
        }
    }

    @Override
    protected void onDestroy() {
        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
        }
        super.onDestroy();
    }
}
