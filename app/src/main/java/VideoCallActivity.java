package com.example.torchlight;

import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraManager;
import android.os.Bundle;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ImageView;
import androidx.appcompat.app.AppCompatActivity;

public class VideoCallActivity extends AppCompatActivity {

    private boolean isTorchOn = false;
    private ImageView flashlightIcon;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_video_call);

        WebView webView = findViewById(R.id.jitsiWebView);
        WebSettings webSettings = webView.getSettings();
        webSettings.setJavaScriptEnabled(true);
        webView.setWebViewClient(new WebViewClient());

        String roomName = "LightLineRoom";
        String url = "https://meet.jit.si/" + roomName;
        webView.loadUrl(url);

        flashlightIcon = findViewById(R.id.flashlightIcon);
        flashlightIcon.setOnClickListener(v -> toggleFlashlight());
    }

    private void toggleFlashlight() {
        CameraManager cameraManager = (CameraManager) getSystemService(CAMERA_SERVICE);
        try {
            String cameraId = cameraManager.getCameraIdList()[0]; // Use back camera
            isTorchOn = !isTorchOn;
            cameraManager.setTorchMode(cameraId, isTorchOn);
            flashlightIcon.setImageResource(isTorchOn ?
                    R.drawable.flashlight_off_24_svg :
                    R.drawable.flashlight_on_24_svg);
        } catch (CameraAccessException e) {
            e.printStackTrace();
        }
    }
}
