package com.example.torchlight;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.media.MediaPlayer;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.ContactsContract;
import android.view.View;
import android.view.animation.ScaleAnimation;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.Switch;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.video.FileOutputOptions;
import androidx.camera.video.PendingRecording;
import androidx.camera.video.Quality;
import androidx.camera.video.QualitySelector;
import androidx.camera.video.Recorder;
import androidx.camera.video.Recording;
import androidx.camera.video.VideoCapture;
import androidx.camera.video.VideoRecordEvent;
import androidx.camera.view.PreviewView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.common.util.concurrent.ListenableFuture;
import org.jitsi.meet.sdk.JitsiMeetActivity;
import org.jitsi.meet.sdk.JitsiMeetConferenceOptions;

import java.io.File;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    private static final int REQUEST_CODE_PERMISSIONS = 101;
    private static final int CONTACT_PICK = 102;
    private final String[] REQUIRED_PERMISSIONS = {
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.READ_CONTACTS
    };

    private PreviewView previewView;
    private ImageView captureButton, flashlightIcon, flipCamera, recordButton, shareButton;
    private Switch shutterSoundToggle;
    private ListView contactListView;

    private boolean isSoundOn = true;
    private boolean isTorchOn = false;
    private boolean isBackCamera = true;
    private boolean isRecording = false;

    private CameraSelector lensFacing = CameraSelector.DEFAULT_BACK_CAMERA;
    private ProcessCameraProvider cameraProvider;
    private Camera camera;
    private Preview preview;
    private ImageCapture imageCapture;
    private VideoCapture<Recorder> videoCapture;
    private Recording recording;
    private ExecutorService cameraExecutor;

    private final ArrayList<String> contactNames = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // Optional: Configure Jitsi once globally
        try {
            JitsiMeetConferenceOptions defaultOptions = new JitsiMeetConferenceOptions.Builder()
                    .setServerURL(new URL("https://meet.jit.si"))
                    .build();
            // JitsiMeetActivity.setDefaultConferenceOptions(defaultOptions); // removed due to SDK error
        } catch (Exception e) {
            e.printStackTrace();
        }

        // UI Initialization
        previewView = findViewById(R.id.previewView);
        captureButton = findViewById(R.id.captureButton);
        flashlightIcon = findViewById(R.id.flashlightIcon);
        flipCamera = findViewById(R.id.flipCamera);
        recordButton = findViewById(R.id.recordButton);
        shutterSoundToggle = findViewById(R.id.shutterSoundToggle);
        contactListView = findViewById(R.id.contactListView);
        shareButton = findViewById(R.id.shareButton);

        shutterSoundToggle.setChecked(true);
        shutterSoundToggle.setOnCheckedChangeListener((btn, isChecked) -> isSoundOn = isChecked);

        contactListView.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, contactNames));
        contactListView.setOnItemClickListener((p, v, pos, id) -> startVideoCall(contactNames.get(pos)));

        findViewById(R.id.yourCallButton).setOnClickListener(v -> {
            Intent pick = new Intent(Intent.ACTION_PICK, ContactsContract.Contacts.CONTENT_URI);
            startActivityForResult(pick, CONTACT_PICK);
        });

        shareButton.setOnClickListener(v -> {
            String roomName = "LightLineRoom";
            String link = "https://meet.jit.si/" + roomName;
            Intent shareIntent = new Intent(Intent.ACTION_SEND);
            shareIntent.setType("text/plain");
            shareIntent.putExtra(Intent.EXTRA_SUBJECT, "Join my video call");
            shareIntent.putExtra(Intent.EXTRA_TEXT, "Click to join: " + link);
            startActivity(Intent.createChooser(shareIntent, "Share via"));
        });

        captureButton.setOnClickListener(v -> takePhoto());

        flipCamera.setOnClickListener(v -> {
            isBackCamera = !isBackCamera;
            lensFacing = isBackCamera ? CameraSelector.DEFAULT_BACK_CAMERA : CameraSelector.DEFAULT_FRONT_CAMERA;
            startCamera();
        });

        flashlightIcon.setOnClickListener(v -> {
            if (camera != null && isBackCamera) {
                isTorchOn = !isTorchOn;
                camera.getCameraControl().enableTorch(isTorchOn);
                flashlightIcon.setImageResource(
                        isTorchOn ? R.drawable.flashlight_off_24_svg : R.drawable.flashlight_on_24_svg);
            } else {
                Toast.makeText(this, "Flash not available on front camera", Toast.LENGTH_SHORT).show();
            }
        });

        recordButton.setOnClickListener(v -> {
            if (!isRecording) startRecording();
            else stopRecording();
        });

        cameraExecutor = Executors.newSingleThreadExecutor();

        if (allPermissionsGranted()) {
            startCamera();
            loadContacts();
        } else {
            ActivityCompat.requestPermissions(this, REQUIRED_PERMISSIONS, REQUEST_CODE_PERMISSIONS);
        }
    }

    private boolean allPermissionsGranted() {
        for (String permission : REQUIRED_PERMISSIONS) {
            if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED)
                return false;
        }
        return true;
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> cameraProviderFuture = ProcessCameraProvider.getInstance(this);
        cameraProviderFuture.addListener(() -> {
            try {
                cameraProvider = cameraProviderFuture.get();
                preview = new Preview.Builder().build();
                imageCapture = new ImageCapture.Builder().build();
                Recorder recorder = new Recorder.Builder()
                        .setQualitySelector(QualitySelector.from(Quality.HD)).build();
                videoCapture = VideoCapture.withOutput(recorder);
                cameraProvider.unbindAll();
                camera = cameraProvider.bindToLifecycle(this, lensFacing, preview, imageCapture, videoCapture);
                preview.setSurfaceProvider(previewView.getSurfaceProvider());
            } catch (ExecutionException | InterruptedException e) {
                e.printStackTrace();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void takePhoto() {
        if (imageCapture == null) return;
        animateButton(captureButton);
        if (isSoundOn) playShutterSound();
        File mediaDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), "TorchCam");
        if (!mediaDir.exists()) mediaDir.mkdirs();
        File photoFile = new File(mediaDir, new SimpleDateFormat("yyyy-MM-dd-HH-mm-ss", Locale.US).format(System.currentTimeMillis()) + ".jpg");
        ImageCapture.OutputFileOptions outputOptions = new ImageCapture.OutputFileOptions.Builder(photoFile).build();
        imageCapture.takePicture(outputOptions, ContextCompat.getMainExecutor(this),
                new ImageCapture.OnImageSavedCallback() {
                    @Override
                    public void onImageSaved(@NonNull ImageCapture.OutputFileResults outputFileResults) {
                        Toast.makeText(MainActivity.this, "Photo saved", Toast.LENGTH_SHORT).show();
                        refreshGallery(MainActivity.this, photoFile);
                    }

                    @Override
                    public void onError(@NonNull ImageCaptureException exception) {
                        Toast.makeText(MainActivity.this, "Photo failed: " + exception.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void startRecording() {
        if (videoCapture == null) return;
        File mediaDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), "TorchCam");
        if (!mediaDir.exists()) mediaDir.mkdirs();
        File videoFile = new File(mediaDir, new SimpleDateFormat("yyyy-MM-dd-HH-mm-ss", Locale.US).format(System.currentTimeMillis()) + ".mp4");
        FileOutputOptions outputOptions = new FileOutputOptions.Builder(videoFile).build();
        PendingRecording pending = videoCapture.getOutput().prepareRecording(this, outputOptions).withAudioEnabled();
        recording = pending.start(ContextCompat.getMainExecutor(this), event -> {
            if (event instanceof VideoRecordEvent.Start) {
                isRecording = true;
                Toast.makeText(this, "Recording Started", Toast.LENGTH_SHORT).show();
                recordButton.setColorFilter(Color.RED);
            } else if (event instanceof VideoRecordEvent.Finalize) {
                isRecording = false;
                Toast.makeText(this, "Video Saved", Toast.LENGTH_SHORT).show();
                recordButton.clearColorFilter();
                refreshGallery(MainActivity.this, videoFile);
            }
        });
    }

    private void stopRecording() {
        if (recording != null) {
            recording.stop();
            recording = null;
        }
    }

    private void playShutterSound() {
        try {
            MediaPlayer mediaPlayer = MediaPlayer.create(this, R.raw.shutter);
            mediaPlayer.setOnCompletionListener(MediaPlayer::release);
            mediaPlayer.start();
        } catch (Exception e) {
            Toast.makeText(this, "Shutter sound missing", Toast.LENGTH_SHORT).show();
        }
    }

    private void refreshGallery(Context context, File file) {
        MediaScannerConnection.scanFile(context, new String[]{file.getAbsolutePath()}, null, null);
    }

    private void animateButton(View button) {
        ScaleAnimation scale = new ScaleAnimation(1f, 1.2f, 1f, 1.2f,
                ScaleAnimation.RELATIVE_TO_SELF, 0.5f,
                ScaleAnimation.RELATIVE_TO_SELF, 0.5f);
        scale.setDuration(100);
        scale.setRepeatCount(1);
        scale.setRepeatMode(ScaleAnimation.REVERSE);
        button.startAnimation(scale);
    }

    private void loadContacts() {
        Cursor cursor = getContentResolver().query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME},
                null, null, null);
        if (cursor != null) {
            while (cursor.moveToNext()) {
                contactNames.add(cursor.getString(0));
            }
            cursor.close();
        }
        ((ArrayAdapter<?>) contactListView.getAdapter()).notifyDataSetChanged();
    }

    private void startVideoCall(String roomName) {
        try {
            String safeRoom = roomName.replaceAll("\\s+", "") + "_" + System.currentTimeMillis();
            JitsiMeetConferenceOptions options = new JitsiMeetConferenceOptions.Builder()
                    .setServerURL(new URL("https://meet.jit.si"))
                    .setRoom(safeRoom)
                    .setAudioMuted(false)
                    .setVideoMuted(false)
                    .build();
            JitsiMeetActivity.launch(this, options);
        } catch (Exception e) {
            e.printStackTrace();
            Toast.makeText(this, "Error starting video call", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == CONTACT_PICK && resultCode == RESULT_OK && data != null) {
            Cursor c = getContentResolver().query(data.getData(),
                    new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME},
                    null, null, null);
            if (c != null && c.moveToFirst()) {
                String name = c.getString(0);
                c.close();
                startVideoCall(name);
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode,
                                           @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_CODE_PERMISSIONS) {
            if (allPermissionsGranted()) {
                startCamera();
                loadContacts();
            } else {
                Toast.makeText(this, "Permissions not granted", Toast.LENGTH_SHORT).show();
                finish();
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cameraExecutor.shutdown();
    }
}
