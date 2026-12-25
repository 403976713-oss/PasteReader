package com.workbuddy.pastereader;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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

    private static final int STATE_IDLE = 0;
    private static final int STATE_PLAYING = 1;
    private static final int STATE_PAUSED = 2;

    /* ---------- Process-wide single TTS engine & single playback loop ----------
     * All state is static so that no matter how the Activity is launched, there is
     * only ONE TextToSpeech client and ONE serial speak() chain in the process.
     * A stale callback from a previous generation can never restart playback. */
    private static TextToSpeech tts;
    private static boolean ttsReady = false;
    private static int state = STATE_IDLE;
    private static int playGeneration = 0;
    private static String lastUtterance = "";
    private static List<Part> currentParts = new ArrayList<>();
    private static int currentPartIndex = 0;
    private static int pausedPartIndex = -1;
    private static String pausedText = "";
    private static float speechRate = 1.0f;
    private static BackgroundColorSpan highlightSpan;
    private static final Handler handler = new Handler(Looper.getMainLooper());
    private static MainActivity ui;

    private EditText input;
    private Button btnSpeak;
    private Button btnPause;
    private TextView status;
    private TextView nowPlaying;
    private TextView speedLabel;
    private SeekBar speedBar;
    private CheckBox autoSpeak;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        initTts(getApplicationContext());
        prefillFromClipboard();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (ui != null && ui != this) {
            clearHighlight();
        }
        ui = this;
        refreshEngineStatus();
        syncUi();
    }

    @Override
    protected void onPause() {
        if (ui == this) ui = null;
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (ui == this) ui = null;
        // Stop any ongoing reading when the app is actually destroyed,
        // but keep the static TTS client alive for fast re-entry.
        stopSpeaking();
        super.onDestroy();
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
        row1.setPadding(0, dp(8), 0, dp(4));

        btnSpeak = button("朗读", 0xFF2F6FED);
        btnPause = button("暂停", 0xFFF59E0B);
        btnPause.setEnabled(false);
        Button btnStop = button("停止", 0xFF6B7280);

        row1.addView(btnSpeak, rowParams());
        row1.addView(btnPause, rowParams());
        row1.addView(btnStop, rowParams());
        root.addView(row1, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setPadding(0, dp(4), 0, dp(8));

        Button btnPaste = button("粘贴", 0xFF374151);
        Button btnClear = button("清空", 0xFF9CA3AF);
        row2.addView(btnPaste, rowParams());
        row2.addView(btnClear, rowParams());
        root.addView(row2, new LinearLayout.LayoutParams(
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
        speedBar.setProgress((int) (speechRate * 10 + 0.5f));
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        barParams.leftMargin = dp(12);
        speedRow.addView(speedBar, barParams);

        speedLabel = new TextView(this);
        speedLabel.setText(String.format(Locale.US, "%.1fx", speechRate));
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
        btnPause.setOnClickListener(v -> pauseOrResume());
        btnStop.setOnClickListener(v -> stopSpeaking());
        btnPaste.setOnClickListener(v -> pasteAndMaybeSpeak());
        btnClear.setOnClickListener(v -> {
            stopSpeaking();
            input.setText("");
        });
        speedBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                setRate(Math.max(0.5f, progress / 10f));
                if (ui != null) {
                    ui.speedLabel.setText(String.format(Locale.US, "%.1fx", speechRate));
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

    private static void setRate(float rate) {
        speechRate = rate;
        if (ttsReady && tts != null) {
            try { tts.setSpeechRate(rate); } catch (Exception ignored) { }
        }
    }

    private static void initTts(Context appContext) {
        if (tts != null) return;
        android.util.Log.i("PasteReader", "creating single TTS client");
        tts = new TextToSpeech(appContext, initStatus -> {
            android.util.Log.i("PasteReader", "TTS init status=" + initStatus
                    + " defaultEngine=" + Settings.Secure.getString(
                            appContext.getContentResolver(), "tts_default_synth"));
            if (initStatus != TextToSpeech.SUCCESS) {
                ttsReady = false;
                postUi(() -> {
                    if (ui != null) {
                        ui.status.setText("语音引擎初始化失败 (" + initStatus
                                + ")，可点「朗读」重试，或检查系统文字转语音设置");
                    }
                });
                TextToSpeech old = tts;
                tts = null;
                if (old != null) old.shutdown();
                return;
            }
            ttsReady = true;
            pickChineseVoice();
            setRate(speechRate);
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String utteranceId) {
                    int gen = generationOf(utteranceId);
                    int idx = partIndexOf(utteranceId);
                    postUi(() -> {
                        if (gen != playGeneration || state != STATE_PLAYING) return;
                        currentPartIndex = idx;
                        if (idx >= 0 && idx < currentParts.size()) {
                            setNowPlaying(currentParts.get(idx).text);
                            highlightPart(idx);
                        }
                    });
                }
                @Override public void onDone(String utteranceId) {
                    int gen = generationOf(utteranceId);
                    postUi(() -> {
                        if (gen != playGeneration || state != STATE_PLAYING) return;
                        if (!utteranceId.equals(lastUtterance)) return;
                        speakSegment(currentPartIndex + 1, gen);
                    });
                }
                @Override public void onError(String utteranceId) {
                    int gen = generationOf(utteranceId);
                    postUi(() -> {
                        if (gen != playGeneration || state != STATE_PLAYING) return;
                        if (!utteranceId.equals(lastUtterance)) return;
                        finishReading("朗读出错");
                    });
                }
            });
            postUi(() -> {
                if (ui != null) ui.refreshEngineStatus();
            });
        });
    }

    // Utterance id format: "g<generation>p<partIndex>"
    private static int generationOf(String utteranceId) {
        if (utteranceId == null || !utteranceId.startsWith("g")) return -1;
        int p = utteranceId.indexOf('p');
        if (p <= 1) return -1;
        try {
            return Integer.parseInt(utteranceId.substring(1, p));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static int partIndexOf(String utteranceId) {
        if (utteranceId == null) return -1;
        int p = utteranceId.indexOf('p');
        if (p < 0) return -1;
        try {
            return Integer.parseInt(utteranceId.substring(p + 1));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static void postUi(Runnable r) {
        handler.post(r);
    }

    private static void setNowPlaying(String text) {
        if (ui != null) ui.nowPlaying.setText(text);
    }

    private static void highlightPart(int idx) {
        clearHighlight();
        if (ui == null || idx < 0 || idx >= currentParts.size()) return;
        Part p = currentParts.get(idx);
        Editable e = ui.input.getText();
        if (p.start < 0 || p.end > e.length() || p.start >= p.end) return;
        highlightSpan = new BackgroundColorSpan(0xFFCFE0FF);
        e.setSpan(highlightSpan, p.start, p.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private static void clearHighlight() {
        if (highlightSpan != null && ui != null) {
            Editable e = ui.input.getText();
            e.removeSpan(highlightSpan);
        }
        highlightSpan = null;
    }

    private static void pickChineseVoice() {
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
        status.setText("系统语音引擎：" + (name == null ? "默认" : name)
                + (ttsReady ? " · 就绪" : " · 连接中"));
    }

    private static void syncUi() {
        if (ui == null) return;
        ui.btnPause.setEnabled(state != STATE_IDLE);
        ui.btnPause.setText(state == STATE_PAUSED ? "继续" : "暂停");
        if (state == STATE_IDLE) {
            ui.nowPlaying.setText("—");
            clearHighlight();
        } else if (state == STATE_PAUSED && pausedPartIndex >= 0
                && pausedPartIndex < currentParts.size()) {
            ui.nowPlaying.setText("已暂停：" + currentParts.get(pausedPartIndex).text);
            highlightPart(pausedPartIndex);
        } else if (state == STATE_PLAYING && currentPartIndex >= 0
                && currentPartIndex < currentParts.size()) {
            ui.nowPlaying.setText(currentParts.get(currentPartIndex).text);
            highlightPart(currentPartIndex);
        }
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
        if (ui == null) return;
        String raw = ui.input.getText().toString();
        if (raw.trim().isEmpty()) {
            Toast.makeText(this, "先粘贴或输入文字", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!ttsReady || tts == null) {
            initTts(getApplicationContext());
            Toast.makeText(this, "正在重新连接语音引擎，请稍后再点朗读", Toast.LENGTH_SHORT).show();
            return;
        }
        currentParts = splitText(raw);
        if (currentParts.isEmpty()) return;
        speakFrom(0);
    }

    private static void speakFrom(int fromIndex) {
        if (currentParts.isEmpty()) return;
        int start = Math.max(0, Math.min(fromIndex, currentParts.size() - 1));
        playGeneration++;
        int gen = playGeneration;
        lastUtterance = "";
        handler.removeCallbacksAndMessages(null);
        if (tts != null) tts.stop();
        clearHighlight();
        state = STATE_PLAYING;
        currentPartIndex = start;
        pausedPartIndex = -1;
        if (ui != null) {
            ui.btnPause.setText("暂停");
            ui.btnPause.setEnabled(true);
            ui.nowPlaying.setText(currentParts.get(start).text);
        }
        highlightPart(start);
        android.util.Log.i("PasteReader", "speakFrom " + start + " gen " + gen
                + " parts " + currentParts.size());
        // Give the engine's stop() a moment to settle before submitting the next utterance.
        handler.postDelayed(() -> {
            if (gen == playGeneration && state == STATE_PLAYING) {
                speakSegment(start, gen);
            }
        }, 150);
    }

    // Only one utterance is ever queued in the engine; the next segment is submitted from onDone.
    private static void speakSegment(int idx, int gen) {
        if (gen != playGeneration || state != STATE_PLAYING || tts == null) return;
        if (idx >= currentParts.size()) {
            finishReading("朗读完毕");
            return;
        }
        currentPartIndex = idx;
        String id = "g" + gen + "p" + idx;
        lastUtterance = id;
        Bundle params = new Bundle();
        params.putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC);
        int res = tts.speak(currentParts.get(idx).text, TextToSpeech.QUEUE_FLUSH, params, id);
        android.util.Log.i("PasteReader", "speak part " + idx + " gen " + gen + " res " + res);
        if (res != TextToSpeech.SUCCESS) {
            finishReading("朗读出错");
            return;
        }
        setNowPlaying(currentParts.get(idx).text);
        highlightPart(idx);
    }

    private static void finishReading(String message) {
        state = STATE_IDLE;
        pausedPartIndex = -1;
        lastUtterance = "";
        if (ui != null) {
            ui.btnPause.setText("暂停");
            ui.btnPause.setEnabled(false);
            ui.nowPlaying.setText(message);
        }
        clearHighlight();
    }

    private static void pauseOrResume() {
        if (state == STATE_PLAYING) {
            playGeneration++;
            handler.removeCallbacksAndMessages(null);
            pausedPartIndex = Math.max(0, Math.min(currentPartIndex, currentParts.size() - 1));
            pausedText = ui != null ? ui.input.getText().toString() : "";
            lastUtterance = "";
            if (tts != null) tts.stop();
            state = STATE_PAUSED;
            if (ui != null) ui.btnPause.setText("继续");
            if (pausedPartIndex < currentParts.size()) {
                setNowPlaying("已暂停：" + currentParts.get(pausedPartIndex).text);
                highlightPart(pausedPartIndex);
            }
            android.util.Log.i("PasteReader", "paused at part " + pausedPartIndex
                    + " gen " + playGeneration);
        } else if (state == STATE_PAUSED) {
            if (!ttsReady || tts == null) {
                if (ui != null) Toast.makeText(ui, "语音引擎暂不可用", Toast.LENGTH_SHORT).show();
                return;
            }
            String currentText = ui != null ? ui.input.getText().toString() : pausedText;
            int resumeFrom = pausedPartIndex;
            if (!currentText.equals(pausedText)) {
                currentParts = splitText(currentText);
                resumeFrom = 0;
            }
            android.util.Log.i("PasteReader", "resume from part " + resumeFrom);
            speakFrom(resumeFrom);
        }
    }

    private static void stopSpeaking() {
        playGeneration++;
        handler.removeCallbacksAndMessages(null);
        lastUtterance = "";
        if (tts != null) {
            tts.stop();
        }
        state = STATE_IDLE;
        pausedPartIndex = -1;
        if (ui != null) {
            ui.btnPause.setText("暂停");
            ui.btnPause.setEnabled(false);
            ui.nowPlaying.setText("—");
        }
        clearHighlight();
        android.util.Log.i("PasteReader", "stopped gen " + playGeneration);
    }

    private static List<Part> splitText(String text) {
        List<Part> out = new ArrayList<>();
        int segStart = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            boolean boundary = c == '\n' || c == '。' || c == '！' || c == '？' || c == '；'
                    || c == '.' || c == '!' || c == '?' || c == ';' || c == '，' || c == ',';
            if ((boundary && (i + 1 - segStart) >= 10) || (i + 1 - segStart) >= 60) {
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
}
