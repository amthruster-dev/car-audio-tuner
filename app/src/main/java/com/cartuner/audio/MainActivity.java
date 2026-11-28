package com.cartuner.audio;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

public class MainActivity extends AppCompatActivity implements PitchDetector.Listener {

    private static final int REQ_RECORD_AUDIO = 1001;

    private PitchDetector pitchDetector;
    private ToneGenerator toneGenerator;
    private TunerMeterView meterView;
    private TextView statusText;
    private TextView detectedFreqText;
    private TextView permissionText;
    private EditText targetFreqInput;
    private Button playButton;
    private ProgressBar micLevelBar;
    private TextView micLevelStatus;

    private volatile double targetFreq = 100.0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        meterView = findViewById(R.id.tunerMeter);
        statusText = findViewById(R.id.statusText);
        detectedFreqText = findViewById(R.id.detectedFreqText);
        permissionText = findViewById(R.id.permissionText);
        targetFreqInput = findViewById(R.id.targetFreqInput);
        playButton = findViewById(R.id.playButton);
        micLevelBar = findViewById(R.id.micLevelBar);
        micLevelStatus = findViewById(R.id.micLevelStatus);

        targetFreqInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                try {
                    double v = Double.parseDouble(s.toString());
                    if (v > 0) {
                        targetFreq = v;
                        toneGenerator.setFrequency(v);
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        });

        pitchDetector = new PitchDetector(this);
        toneGenerator = new ToneGenerator();
        toneGenerator.setFrequency(targetFreq);

        playButton.setOnClickListener(v -> {
            if (toneGenerator.isPlaying()) {
                toneGenerator.stop();
                playButton.setText("▶ PLAY TONE");
            } else {
                toneGenerator.start();
                playButton.setText("■ STOP TONE");
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        checkPermissionAndStart();
    }

    @Override
    protected void onPause() {
        super.onPause();
        pitchDetector.stop();
        toneGenerator.stop();
        playButton.setText("▶ PLAY TONE");
    }

    private void checkPermissionAndStart() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED) {
            permissionText.setVisibility(android.view.View.GONE);
            pitchDetector.start();
        } else {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.RECORD_AUDIO}, REQ_RECORD_AUDIO);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_RECORD_AUDIO) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                permissionText.setVisibility(android.view.View.GONE);
                pitchDetector.start();
            } else {
                permissionText.setVisibility(android.view.View.VISIBLE);
            }
        }
    }

    @Override
    public void onPitchDetected(double freqHz, double amplitude) {
        runOnUiThread(() -> {
            updateMicLevel(amplitude);

            if (freqHz <= 0) {
                statusText.setText("LISTENING...");
                statusText.setTextColor(0xFFAAAAAA);
                detectedFreqText.setText("-- Hz");
                meterView.setCentsOffset(0, false);
                return;
            }

            double cents = 1200.0 * (Math.log(freqHz / targetFreq) / Math.log(2));
            meterView.setCentsOffset((float) cents, true);
            detectedFreqText.setText(String.format("%.1f Hz", freqHz));

            if (Math.abs(cents) <= 5) {
                statusText.setText("IN TUNE");
                statusText.setTextColor(0xFF4CD964);
            } else if (cents < 0) {
                statusText.setText("MOVE UP ▲");
                statusText.setTextColor(0xFFFF3B30);
            } else {
                statusText.setText("MOVE DOWN ▼");
                statusText.setTextColor(0xFFFF3B30);
            }
        });
    }

    // RMS (0.0-1.0) -> 0-100 meter scale. Uses a log mapping so quiet signals
    // still show visible movement, similar to a real VU meter.
    private void updateMicLevel(double rms) {
        int percent;
        if (rms <= 0.0001) {
            percent = 0;
        } else {
            double db = 20 * Math.log10(rms); // roughly -80 (very quiet) to 0 (full scale)
            double normalized = (db + 60) / 60.0; // map -60dB..0dB to 0..1
            percent = (int) Math.round(Math.max(0, Math.min(1, normalized)) * 100);
        }
        micLevelBar.setProgress(percent);

        if (percent < 15) {
            micLevelStatus.setText("TOO QUIET — move closer or raise volume");
            micLevelStatus.setTextColor(0xFFAAAAAA);
            micLevelBar.getProgressDrawable().setTint(0xFFAAAAAA);
        } else if (percent > 90) {
            micLevelStatus.setText("TOO LOUD — may be clipping");
            micLevelStatus.setTextColor(0xFFFF3B30);
            micLevelBar.getProgressDrawable().setTint(0xFFFF3B30);
        } else {
            micLevelStatus.setText("GOOD LEVEL");
            micLevelStatus.setTextColor(0xFF4CD964);
            micLevelBar.getProgressDrawable().setTint(0xFF4CD964);
        }
    }
}
