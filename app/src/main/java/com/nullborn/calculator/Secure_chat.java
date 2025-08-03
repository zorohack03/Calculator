package com.nullborn.calculator;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.RelativeLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.integration.android.IntentIntegrator;
import com.google.zxing.integration.android.IntentResult;
import com.google.zxing.qrcode.QRCodeWriter;

import java.io.BufferedReader;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class Secure_chat extends AppCompatActivity {

    // UI Components
    private EditText messageInput;
    private TextView chatDisplay;
    private Spinner contactSelector;
    private ImageButton sendButton;
    private ImageButton buttonGenerateQR;
    private ImageButton buttonScanQR;
    private ImageButton calcButton;
    private ImageView qrImageView;

    // Data
    private Map<String, String> contactMap = new HashMap<>();

    // Network related
    private volatile boolean isListening = false;
    private DatagramSocket receiveSocket = null;
    private WifiManager.MulticastLock multicastLock = null;
    private Thread receiveThread = null;
    private boolean permissionsRequested = false;

    // Runtime permissions request launcher
    private final ActivityResultLauncher<String[]> requestPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), permissions -> {
                boolean allGranted = true;
                StringBuilder deniedPermissions = new StringBuilder();
                
                for (Map.Entry<String, Boolean> entry : permissions.entrySet()) {
                    if (Boolean.FALSE.equals(entry.getValue())) {
                        allGranted = false;
                        deniedPermissions.append(entry.getKey()).append("\n");
                    }
                }
                
                if (allGranted) {
                    Log.d("SecureChat", "✅ ALL PERMISSIONS GRANTED - Starting message listener");
                    Toast.makeText(this, "✅ Permissions granted - App ready!", Toast.LENGTH_SHORT).show();
                    startMessageListener();
                } else {
                    Log.w("SecureChat", "❌ Some permissions denied: " + deniedPermissions.toString());
                    Toast.makeText(this, "❌ Some permissions denied. Trying to start anyway...", Toast.LENGTH_LONG).show();
                    startMessageListener();
                }
            });

    @SuppressLint("MissingInflatedId")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_secure_chat);

        initializeViews();
        setupClickListeners();

        loadContacts();

        if (!isListening) {
            new Thread(() -> {
                try {
                    PGPKeyManager.ensureKeysExist(this);
                    runOnUiThread(() -> {
                        Log.d("SecureChat", "Keys initialized successfully");
                        checkAndRequestPermissions();
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        Toast.makeText(this, "Key generation failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        Log.e("SecureChat", "Key generation failed", e);
                        checkAndRequestPermissions();
                    });
                }
            }).start();
        }
    }

    private void initializeViews() {
        messageInput = findViewById(R.id.messageInput);
        chatDisplay = findViewById(R.id.chatDisplay);
        contactSelector = findViewById(R.id.contactSelector);
        sendButton = findViewById(R.id.sendButton);
        buttonGenerateQR = findViewById(R.id.qrcode);
        buttonScanQR = findViewById(R.id.scanner);
        calcButton = findViewById(R.id.calc);
        qrImageView = findViewById(R.id.qrImageView);

        qrImageView.setVisibility(View.GONE);
    }

    private void setupClickListeners() {
        sendButton.setOnClickListener(v -> sendMessage());

        calcButton.setOnClickListener(v -> {
            Intent intent = new Intent(Secure_chat.this, MainActivity.class);
            startActivity(intent);
        });

        buttonGenerateQR.setOnClickListener(v -> {
            Toast.makeText(this, "Generating QR code...", Toast.LENGTH_SHORT).show();
            new Thread(() -> {
                try {
                    Log.d("SecureChat", "Ensuring keys exist...");
                    PGPKeyManager.ensureKeysExist(this);
                    
                    Log.d("SecureChat", "Getting public key...");
                    String pubKey = PGPKeyManager.getPublicKey(this);
                    if (pubKey == null || pubKey.trim().isEmpty()) {
                        throw new IOException("Public key is null or empty");
                    }
                    
                    Log.d("SecureChat", "🔑 FULL PUBLIC KEY ANALYSIS:");
                    Log.d("SecureChat", "📏 Total length: " + pubKey.length());
                    Log.d("SecureChat", "🔤 First 200 chars: " + pubKey.substring(0, Math.min(200, pubKey.length())));
                    Log.d("SecureChat", "🔤 Last 200 chars: " + pubKey.substring(Math.max(0, pubKey.length() - 200)));
                    Log.d("SecureChat", "✅ Contains BEGIN: " + pubKey.contains("BEGIN PGP PUBLIC KEY BLOCK"));
                    Log.d("SecureChat", "✅ Contains END: " + pubKey.contains("END PGP PUBLIC KEY BLOCK"));
                    Log.d("SecureChat", "📊 Line count: " + pubKey.split("\n").length);
                    
                    try {
                        String testEncrypted = PGPHelper.encrypt("test", pubKey);
                        Log.d("SecureChat", "✅ KEY SELF-TEST: Key is valid for encryption");
                    } catch (Exception testError) {
                        Log.e("SecureChat", "❌ KEY SELF-TEST: Generated key is invalid: " + testError.getMessage());
                        throw new IOException("Generated key failed self-test: " + testError.getMessage());
                    }
                    
                    runOnUiThread(() -> {
                        try {
                            generateQRCode(pubKey);
                            qrImageView.setVisibility(View.VISIBLE);
                            Toast.makeText(this, "QR Code generated successfully", Toast.LENGTH_SHORT).show();
                        } catch (Exception e) {
                            Toast.makeText(this, "QR generation failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                            Log.e("SecureChat", "QR generation failed", e);
                        }
                    });
                    
                } catch (Exception e) {
                    Log.e("SecureChat", "Failed to generate QR code", e);
                    
                    runOnUiThread(() -> {
                        Toast.makeText(this, "Failed to generate QR code: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    });
                    
                    try {
                        Log.d("SecureChat", "Attempting to regenerate keys...");
                        PGPKeyManager.forceRegenerateKeys(this);
                        
                        String pubKey = PGPKeyManager.getPublicKey(this);
                        runOnUiThread(() -> {
                            try {
                                generateQRCode(pubKey);
                                qrImageView.setVisibility(View.VISIBLE);
                                Toast.makeText(this, "Keys regenerated and QR code created", Toast.LENGTH_SHORT).show();
                            } catch (Exception qrError) {
                                Toast.makeText(this, "QR generation still failed: " + qrError.getMessage(), Toast.LENGTH_LONG).show();
                                Log.e("SecureChat", "QR generation still failed", qrError);
                            }
                        });
                        
                    } catch (Exception regenerateError) {
                        runOnUiThread(() -> {
                            Toast.makeText(this, "Failed to regenerate keys: " + regenerateError.getMessage(), Toast.LENGTH_LONG).show();
                        });
                        Log.e("SecureChat", "Failed to regenerate keys", regenerateError);
                    }
                }
            }).start();
        });

        buttonScanQR.setOnClickListener(v -> {
            IntentIntegrator integrator = new IntentIntegrator(Secure_chat.this);
            integrator.setPrompt("Scan a QR Code");
            integrator.setBeepEnabled(true);
            integrator.setOrientationLocked(false);
            integrator.initiateScan();
        });
        
        buttonGenerateQR.setOnLongClickListener(v -> {
            showKeyInfo();
            return true;
        });

        RelativeLayout rootLayout = findViewById(R.id.rootLayout);
        if (rootLayout != null) {
            rootLayout.setOnTouchListener((v, event) -> {
                if (qrImageView.getVisibility() == View.VISIBLE) {
                    int[] loc = new int[2];
                    qrImageView.getLocationOnScreen(loc);

                    int qrLeft = loc[0];
                    int qrTop = loc[1];
                    int qrRight = qrLeft + qrImageView.getWidth();
                    int qrBottom = qrTop + qrImageView.getHeight();

                    float x = event.getRawX();
                    float y = event.getRawY();

                    boolean isOutsideQR = !(x >= qrLeft && x <= qrRight && y >= qrTop && y <= qrBottom);

                    if (isOutsideQR) {
                        qrImageView.setVisibility(View.GONE);
                    }
                }
                return false;
            });
        }
    }

    private void generateQRCode(String text) {
        QRCodeWriter writer = new QRCodeWriter();
        try {
            Log.d("SecureChat", "🔲 Generating QR code for " + text.length() + " characters");
            
            String compressedData = compressKeyData(text);
            Log.d("SecureChat", "📦 Compressed from " + text.length() + " to " + compressedData.length() + " characters");
            
            int size = 1000; 
            
            Map<com.google.zxing.EncodeHintType, Object> hints = new HashMap<>();
            hints.put(com.google.zxing.EncodeHintType.ERROR_CORRECTION, 
                     com.google.zxing.qrcode.decoder.ErrorCorrectionLevel.L); 
            hints.put(com.google.zxing.EncodeHintType.CHARACTER_SET, "UTF-8");
            hints.put(com.google.zxing.EncodeHintType.MARGIN, 1); 
            
            com.google.zxing.common.BitMatrix bitMatrix = writer.encode(
                compressedData, 
                BarcodeFormat.QR_CODE, 
                size, 
                size,
                hints
            );
            
            Bitmap bitmap = toBitmap(bitMatrix);
            qrImageView.setImageBitmap(bitmap);
            
            Log.d("SecureChat", "✅ QR code generated successfully, size: " + size + "x" + size + ", data: " + compressedData.length() + " chars");
            
        } catch (WriterException e) {
            Log.e("SecureChat", "❌ QR Generation failed for " + text.length() + " chars: " + e.getMessage());
            
            try {
                String ultraCompressed = ultraCompressKeyData(text);
                Log.d("SecureChat", "🗜️ Ultra-compressed to " + ultraCompressed.length() + " characters");
                
                com.google.zxing.common.BitMatrix bitMatrix = writer.encode(
                    ultraCompressed, 
                    BarcodeFormat.QR_CODE, 
                    1000, 
                    1000
                );
                
                Bitmap bitmap = toBitmap(bitMatrix);
                qrImageView.setImageBitmap(bitmap);
                
                Toast.makeText(this, "✅ QR code generated with ultra compression", Toast.LENGTH_SHORT).show();
                
            } catch (Exception fallbackError) {
                Log.e("SecureChat", "❌ Even ultra compression failed: " + fallbackError.getMessage());
                Toast.makeText(this, "❌ Key too large for QR code: " + fallbackError.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
    }
    
    private String compressKeyData(String keyData) {
        try {
            Log.d("SecureChat", "📦 Starting compression of " + keyData.length() + " character key");
            
            String[] lines = keyData.split("\n");
            StringBuilder base64Lines = new StringBuilder();
            String checksumLine = "";
            
            boolean inKeyData = false;
            for (String line : lines) {
                line = line.trim();
                if (line.startsWith("-----BEGIN PGP PUBLIC KEY BLOCK-----")) {
                    inKeyData = true;
                    continue;
                }
                if (line.startsWith("-----END PGP PUBLIC KEY BLOCK-----")) {
                    break;
                }
                if (inKeyData && !line.isEmpty() && !line.startsWith("Version:") && !line.startsWith("Comment:")) {
                    if (line.startsWith("=")) {
                        checksumLine = line;
                    } else {
                        base64Lines.append(line);
                    }
                }
            }
            
            String compressed = "COMP:" + base64Lines.toString() + "|" + checksumLine;
            Log.d("SecureChat", "📦 Compression complete: " + keyData.length() + " → " + compressed.length() + " chars");
            Log.d("SecureChat", "📦 Base64 length: " + base64Lines.length() + ", Checksum: " + checksumLine);
            return compressed;
            
        } catch (Exception e) {
            Log.e("SecureChat", "Compression failed, using original: " + e.getMessage());
            return keyData;
        }
    }
    
    private String ultraCompressKeyData(String keyData) {
        try {
            String[] lines = keyData.split("\n");
            StringBuilder base64Only = new StringBuilder();
            String checksumLine = "";
            
            boolean inKeyData = false;
            for (String line : lines) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("Version:") || line.startsWith("Comment:")) {
                    continue;
                }
                if (line.startsWith("-----BEGIN")) {
                    inKeyData = true;
                    continue;
                }
                if (line.startsWith("-----END")) {
                    break;
                }
                if (inKeyData) {
                    if (line.startsWith("=")) {
                        checksumLine = line;
                    } else {
                        base64Only.append(line);
                    }
                }
            }
            
            String withChecksum = "ULTRA:" + base64Only.toString() + "|" + checksumLine;
            String withoutChecksum = "ULTRA:" + base64Only.toString();
            
            if (checksumLine.length() <= 10 && withChecksum.length() < 2900) {
                Log.d("SecureChat", "🗜️ ULTRA compression with checksum: " + withChecksum.length() + " chars");
                return withChecksum;
            } else {
                Log.d("SecureChat", "🗜️ ULTRA compression without checksum: " + withoutChecksum.length() + " chars");
                return withoutChecksum;
            }
            
        } catch (Exception e) {
            Log.e("SecureChat", "Ultra compression failed: " + e.getMessage());
            return compressKeyData(keyData);
        }
    }

    private Bitmap toBitmap(com.google.zxing.common.BitMatrix matrix) {
        int width = matrix.getWidth();
        int height = matrix.getHeight();
        Bitmap bmp = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565);
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                bmp.setPixel(x, y, matrix.get(x, y) ? 0xFF000000 : 0xFFFFFFFF);
            }
        }
        return bmp;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        IntentResult result = IntentIntegrator.parseActivityResult(requestCode, resultCode, data);
        if (result != null && result.getContents() != null) {
            String scannedData = result.getContents();
            saveScannedKeyWithName(scannedData);
        } else {
            super.onActivityResult(requestCode, resultCode, data);
        }
    }

    private void saveScannedKeyWithName(String keyData) {
        Log.d("SecureChat", "🔍 SCANNED QR CODE DATA:");
        Log.d("SecureChat", "📏 Length: " + keyData.length());
        Log.d("SecureChat", "🔤 First 100 chars: " + keyData.substring(0, Math.min(100, keyData.length())));
        Log.d("SecureChat", "🔤 Last 100 chars: " + keyData.substring(Math.max(0, keyData.length() - 100)));
        
        String decompressedKey = decompressKeyData(keyData);
        Log.d("SecureChat", "📦 Decompressed from " + keyData.length() + " to " + decompressedKey.length() + " characters");
        
        Log.d("SecureChat", "✅ Contains BEGIN: " + decompressedKey.contains("BEGIN PGP PUBLIC KEY BLOCK"));
        Log.d("SecureChat", "✅ Contains END: " + decompressedKey.contains("END PGP PUBLIC KEY BLOCK"));
        
        try {
            String analysis = analyzeKeyStructure(decompressedKey);
            Log.d("SecureChat", "📊 KEY ANALYSIS:\n" + analysis);
            
            String testMessage = "test";
            String encrypted = PGPHelper.encrypt(testMessage, decompressedKey);
            Log.d("SecureChat", "✅ KEY VALIDATION: Key is VALID - encryption test passed");
            Toast.makeText(this, "✅ Valid PGP key detected!", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Log.e("SecureChat", "❌ KEY VALIDATION: Key is INVALID - " + e.getMessage());
            Toast.makeText(this, "❌ Invalid PGP key: " + e.getMessage(), Toast.LENGTH_LONG).show();
            
            String analysis = analyzeKeyStructure(decompressedKey);
            
            new AlertDialog.Builder(this)
                .setTitle("❌ Invalid Key Detected")
                .setMessage("The scanned QR code is not a valid PGP key.\n\n" +
                           "Original Length: " + keyData.length() + " chars\n" +
                           "Decompressed Length: " + decompressedKey.length() + " chars\n" +
                           "Contains BEGIN: " + decompressedKey.contains("BEGIN PGP PUBLIC KEY BLOCK") + "\n" +
                           "Contains END: " + decompressedKey.contains("END PGP PUBLIC KEY BLOCK") + "\n\n" +
                           "Analysis:\n" + analysis + "\n\n" +
                           "Error: " + e.getMessage())
                .setPositiveButton("OK", null)
                .show();
            return;
        }

        final String finalKeyData = decompressedKey;

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Enter Contact Name");

        final EditText input = new EditText(this);
        builder.setView(input);

        builder.setPositiveButton("Save", (dialog, which) -> {
            String name = input.getText().toString().trim();
            if (name.isEmpty()) {
                Toast.makeText(this, "Name cannot be empty", Toast.LENGTH_SHORT).show();
                return;
            }
            if (finalKeyData == null || finalKeyData.trim().isEmpty() ||
                !finalKeyData.contains("BEGIN PGP PUBLIC KEY BLOCK") ||
                !finalKeyData.contains("END PGP PUBLIC KEY BLOCK") ||
                finalKeyData.length() < 300) {
                Toast.makeText(this, "Invalid or incomplete PGP key. Please scan a valid QR code.", Toast.LENGTH_SHORT).show();
                return;
            }

            java.io.File contactDir = new java.io.File(getExternalFilesDir(null), "contact");
            if (!contactDir.exists()) contactDir.mkdirs();
            java.io.File contactsFile = new java.io.File(contactDir, "contacts.txt");
            boolean isDuplicate = false;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(new java.io.FileInputStream(contactsFile)))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String[] parts = line.split("\\|\\|\\|", 2);
                    if (parts.length == 2 && parts[0].trim().equalsIgnoreCase(name)) {
                        isDuplicate = true;
                        break;
                    }
                }
            } catch (IOException ignore) {}
            if (isDuplicate) {
                Toast.makeText(this, "Contact name already exists", Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                String keyOneLine = finalKeyData.replace("\n", "<NL>");
                java.io.FileOutputStream fos = new java.io.FileOutputStream(contactsFile, true); // append mode
                fos.write((name + "|||" + keyOneLine + "\n").getBytes());
                fos.close();
                Toast.makeText(this, "✅ Contact saved successfully!", Toast.LENGTH_SHORT).show();
                loadContacts();
            } catch (IOException e) {
                Toast.makeText(this, "Failed to save contact", Toast.LENGTH_SHORT).show();
                Log.e("SecureChat", "Failed to save contact", e);
            }
        });

        builder.setNegativeButton("Cancel", (dialog, which) -> dialog.cancel());
        builder.show();
    }

    private void loadContacts() {
        contactMap.clear();
        List<String> names = new ArrayList<>();

        try {
            java.io.File contactDir = new java.io.File(getExternalFilesDir(null), "contact");
            java.io.File contactsFile = new java.io.File(contactDir, "contacts.txt");
            BufferedReader reader = new BufferedReader(new InputStreamReader(new java.io.FileInputStream(contactsFile)));
            String line;
            while ((line = reader.readLine()) != null) {
                String[] parts = line.split("\\|\\|\\|", 2);
                if (parts.length == 2 && !parts[0].trim().isEmpty() && !parts[1].trim().isEmpty()) {
                    String key = parts[1].replace("<NL>", "\n");
                    contactMap.put(parts[0].trim(), key);
                    names.add(parts[0].trim());
                }
            }
            reader.close();
        } catch (IOException e) {
            Log.d("SecureChat", "No contacts file found or error reading contacts");
        }

        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        contactSelector.setAdapter(adapter);
    }

    private void sendMessage() {
        String message = messageInput.getText().toString().trim();
        if (message.isEmpty()) {
            Toast.makeText(this, "Message cannot be empty", Toast.LENGTH_SHORT).show();
            return;
        }

        if (contactSelector.getSelectedItem() == null) {
            Toast.makeText(this, "Please select a contact first", Toast.LENGTH_SHORT).show();
            return;
        }

        String selectedName = contactSelector.getSelectedItem().toString();
        String recipientPublicKey = contactMap.get(selectedName);

        Log.d("SecureChat", "[DEBUG] Loaded public key for '" + selectedName + "': " + (recipientPublicKey != null ? recipientPublicKey.substring(0, Math.min(100, recipientPublicKey.length())) : "null"));
        Log.d("SecureChat", "[DEBUG] Loaded public key length: " + (recipientPublicKey != null ? recipientPublicKey.length() : "null"));

        if (recipientPublicKey == null || recipientPublicKey.trim().isEmpty()) {
            Toast.makeText(this, "No public key found for " + selectedName, Toast.LENGTH_LONG).show();
            return;
        }

        if (!checkNetworkPermissions()) {
            requestNetworkPermissions();
            return;
        }

        Toast.makeText(this, "Encrypting message...", Toast.LENGTH_SHORT).show();
        sendButton.setEnabled(false);

        Log.d("SecureChat", "Original message: " + message);
        Log.d("SecureChat", "Recipient: " + selectedName);

        new Thread(() -> {
            try {
                Log.d("SecureChat", "Starting encryption...");
                String encrypted = PGPHelper.encrypt(message, recipientPublicKey);

                if (encrypted == null || encrypted.trim().isEmpty()) {
                    throw new Exception("Encryption returned empty result");
                }

                Log.d("SecureChat", "Encryption successful, message length: " + encrypted.length());

                InetAddress broadcastAddress = getBroadcastAddress();
                if (broadcastAddress == null) {
                    throw new Exception("Unable to determine broadcast address");
                }
                byte[] data = encrypted.getBytes(StandardCharsets.UTF_8);

                runOnUiThread(() -> Toast.makeText(this, "Sending message...", Toast.LENGTH_SHORT).show());

                try (DatagramSocket socket = new DatagramSocket()) {
                    socket.setBroadcast(true);
                    socket.setReuseAddress(true);

                    DatagramPacket packet = new DatagramPacket(
                            data,
                            data.length,
                            broadcastAddress,
                            8888
                    );

                    Log.d("SecureChat", "Sending packet to " + broadcastAddress + ", length: " + data.length);
                    socket.send(packet);

                    runOnUiThread(() -> {
                        appendToChat("Me: " + message);
                        messageInput.setText("");
                        Toast.makeText(this, "Message sent successfully", Toast.LENGTH_SHORT).show();
                    });
                }

            } catch (Exception e) {
                Log.e("SecureChat", "Error sending message", e);
                String errorMsg = "Error: " + e.getMessage();
                runOnUiThread(() -> {
                    Toast.makeText(this, errorMsg, Toast.LENGTH_LONG).show();
                    appendToChat(errorMsg);
                });
            } finally {
                runOnUiThread(() -> sendButton.setEnabled(true));
            }
        }).start();
    }

    private void checkAndRequestPermissions() {
        if (permissionsRequested) {
            Log.d("SecureChat", "Permissions already requested, skipping");
            return;
        }
        
        List<String> essentialPermissions = new ArrayList<>();
        
        Log.d("SecureChat", "Android version: " + Build.VERSION.SDK_INT);
        
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_WIFI_STATE)
                != PackageManager.PERMISSION_GRANTED) {
            essentialPermissions.add(Manifest.permission.ACCESS_WIFI_STATE);
        }
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) { 
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.NEARBY_WIFI_DEVICES)
                    != PackageManager.PERMISSION_GRANTED) {
                essentialPermissions.add(Manifest.permission.NEARBY_WIFI_DEVICES);
                Log.d("SecureChat", "Adding NEARBY_WIFI_DEVICES permission for Android 13+ (API " + Build.VERSION.SDK_INT + ")");
            }
        } else {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                    != PackageManager.PERMISSION_GRANTED) {
                essentialPermissions.add(Manifest.permission.ACCESS_FINE_LOCATION);
                Log.d("SecureChat", "Adding ACCESS_FINE_LOCATION permission for Android 12 and below (API " + Build.VERSION.SDK_INT + ")");
            }
        }
        
        if (!essentialPermissions.isEmpty()) {
            Log.d("SecureChat", "Requesting permissions: " + essentialPermissions);
            permissionsRequested = true;
            
            String message;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                message = "This app needs WiFi permissions to communicate with nearby devices securely. Please grant the 'Nearby WiFi devices' permission.";
            } else {
                message = "This app needs WiFi and location permissions to communicate with nearby devices securely. Please grant all permissions.";
            }
            
            new AlertDialog.Builder(this)
                .setTitle("Permissions Required")
                .setMessage(message)
                .setPositiveButton("Grant Permissions", (dialog, which) -> {
                    requestPermissionLauncher.launch(essentialPermissions.toArray(new String[0]));
                })
                .setNegativeButton("Cancel", (dialog, which) -> {
                    Toast.makeText(this, "App cannot function without permissions", Toast.LENGTH_LONG).show();
                    permissionsRequested = false; // Allow retry
                })
                .show();
        } else {
            Log.d("SecureChat", "All permissions granted, starting listener");
            startMessageListener();
        }
    }


    @SuppressLint("MissingPermission")
    private void startMessageListener() {
        if (!isListening) {
            startListeningForMessages();
        }
    }

    private void startListeningForMessages() {
        if (isListening) {
            Log.d("SecureChat", "Already listening for messages");
            return;
        }

        new Thread(() -> {
            try {
                WifiManager wifi = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
                if (wifi == null) {
                    throw new RuntimeException("Cannot get WifiManager");
                }

                multicastLock = wifi.createMulticastLock("pgp_chat_multicast_lock");
                multicastLock.setReferenceCounted(true);
                multicastLock.acquire();

                receiveSocket = new DatagramSocket(null);
                receiveSocket.setReuseAddress(true);
                receiveSocket.setBroadcast(true);
                receiveSocket.setReceiveBufferSize(65535);
                receiveSocket.bind(new InetSocketAddress(8888));

                Log.d("SecureChat", "🔊 Socket created and bound to port 8888");

                isListening = true;

                receiveThread = new Thread(this::receiveMessages);
                receiveThread.start();
                
                runOnUiThread(() -> {
                    Toast.makeText(this, "🔊 Listening for messages on port 8888", Toast.LENGTH_SHORT).show();
                    appendToChat("📡 App is now listening for encrypted messages...");
                });

            } catch (Exception e) {
                Log.e("SecureChat", "Failed to initialize socket", e);
                runOnUiThread(() -> {
                    Toast.makeText(this, "Error starting listener: " + e.getMessage(),
                            Toast.LENGTH_LONG).show();
                });
                cleanupSocket();
            }
        }).start();
    }

    private void receiveMessages() {
        byte[] buffer = new byte[65535];
        DatagramPacket packet = new DatagramPacket(buffer, buffer.length);

        Log.d("SecureChat", "Started listening for messages on port 8888");

        while (isListening && !Thread.currentThread().isInterrupted()) {
            try {
                receiveSocket.receive(packet);
                String encrypted = new String(
                        packet.getData(),
                        packet.getOffset(),
                        packet.getLength(),
                        StandardCharsets.UTF_8
                );

                Log.d("SecureChat", "Received message from " + packet.getAddress() +
                        ", length: " + encrypted.length());

                if (encrypted.length() < 10) {
                    Log.w("SecureChat", "Received message too short, ignoring");
                    continue;
                }
                processReceivedMessage(encrypted);

            } catch (SocketException e) {
                if (isListening) {
                    Log.e("SecureChat", "Socket error in receive loop", e);
                }
                break;
            } catch (Exception e) {
                Log.e("SecureChat", "Error receiving message", e);
                runOnUiThread(() -> appendToChat("Error: " + e.getMessage()));

                try {
                    Thread.sleep(1000);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }

        Log.d("SecureChat", "Stopped listening for messages");
    }

    private void processReceivedMessage(String encrypted) {
        new Thread(() -> {
            try {
                Log.d("SecureChat", "Attempting to decrypt message...");
                String decrypted = PGPHelper.decrypt(Secure_chat.this, encrypted);

                if (decrypted == null || decrypted.trim().isEmpty()) {
                    throw new Exception("Decryption returned empty result");
                }

                Log.d("SecureChat", "Decryption successful");

                runOnUiThread(() -> {
                    appendToChat("Friend: " + decrypted);
                    Toast.makeText(Secure_chat.this, "New message received", Toast.LENGTH_SHORT).show();
                });

            } catch (Exception e) {
            // Ignore all decryption failures: do not show or append anything in the app
            Log.d("SecureChat", "[INFO] Ignored message: decryption failed or not intended for this user");
            // (No UI update, no error shown)
            }
        }).start();
    }

    private void cleanupSocket() {
        isListening = false;

        if (receiveSocket != null && !receiveSocket.isClosed()) {
            try {
                receiveSocket.close();
            } catch (Exception e) {
                Log.e("SecureChat", "Error closing socket", e);
            }
            receiveSocket = null;
        }

        if (multicastLock != null && multicastLock.isHeld()) {
            try {
                multicastLock.release();
            } catch (Exception e) {
                Log.e("SecureChat", "Error releasing multicast lock", e);
            }
            multicastLock = null;
        }

        if (receiveThread != null) {
            try {
                receiveThread.interrupt();
                receiveThread.join(1000);
            } catch (Exception e) {
                Log.e("SecureChat", "Error stopping receive thread", e);
            }
            receiveThread = null;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!isListening && !permissionsRequested) {
            checkAndRequestPermissions();
        }

        if (chatDisplay != null) {
            chatDisplay.post(() -> {
                if (chatDisplay.getLayout() != null) {
                    int scrollAmount = chatDisplay.getLayout().getLineTop(chatDisplay.getLineCount()) - chatDisplay.getHeight();
                    if (scrollAmount > 0) {
                        chatDisplay.scrollTo(0, scrollAmount);
                    } else {
                        chatDisplay.scrollTo(0, 0);
                    }
                }
            });
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        cleanupSocket();
    }

    @Override
    protected void onDestroy() {
        cleanupSocket();
        super.onDestroy();
    }

    private boolean checkNetworkPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.NEARBY_WIFI_DEVICES) == PackageManager.PERMISSION_GRANTED;
        } else {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        }
    }

    private void requestNetworkPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ActivityCompat.requestPermissions(
                    this,
                    new String[]{
                            Manifest.permission.NEARBY_WIFI_DEVICES
                    },
                    1001
            );
        } else {
            ActivityCompat.requestPermissions(
                    this,
                    new String[]{
                            Manifest.permission.ACCESS_FINE_LOCATION
                    },
                    1001
            );
        }
    }

    private InetAddress getBroadcastAddress() {
        try {
            WifiManager wifi = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            if (wifi == null) {
                return InetAddress.getByName("255.255.255.255");
            }

            android.net.DhcpInfo dhcp = wifi.getDhcpInfo();
            if (dhcp == null) {
                return InetAddress.getByName("255.255.255.255");
            }

            int broadcast = (dhcp.ipAddress & dhcp.netmask) | ~dhcp.netmask;
            byte[] quads = new byte[4];
            for (int k = 0; k < 4; k++) {
                quads[k] = (byte) ((broadcast >> k * 8) & 0xFF);
            }
            return InetAddress.getByAddress(quads);
        } catch (Exception e) {
            Log.e("SecureChat", "Error getting broadcast address", e);
            try {
                return InetAddress.getByName("255.255.255.255");
            } catch (Exception ex) {
                return null;
            }
        }
    }

    private String decompressKeyData(String compressedData) {
        try {
            if (compressedData.startsWith("COMP:")) {
                String cleanKey = compressedData.substring(5);
                
                Log.d("SecureChat", "📦 Decompressing COMP format, clean key length: " + cleanKey.length());
                
                String[] parts = cleanKey.split("\\|", 2);
                if (parts.length != 2) {
                    Log.e("SecureChat", "❌ Invalid COMP format - missing checksum separator");
                    return compressedData;
                }
                
                String base64Data = parts[0];
                String checksumLine = parts[1];
                
                Log.d("SecureChat", "📦 Base64 data length: " + base64Data.length() + ", Checksum: " + checksumLine);
                
                StringBuilder reconstructed = new StringBuilder();
                reconstructed.append("-----BEGIN PGP PUBLIC KEY BLOCK-----\n");
                reconstructed.append("Version: BCPG v1.70\n");
                reconstructed.append("\n");
                
                int pos = 0;
                while (pos < base64Data.length()) {
                    int end = Math.min(pos + 64, base64Data.length());
                    String line = base64Data.substring(pos, end);
                    reconstructed.append(line).append("\n");
                    pos = end;
                }
                
                if (!checksumLine.isEmpty()) {
                    reconstructed.append(checksumLine).append("\n");
                }
                
                reconstructed.append("-----END PGP PUBLIC KEY BLOCK-----\n");
                
                String result = reconstructed.toString();
                Log.d("SecureChat", "📦 Decompressed COMP format successfully, final length: " + result.length());
                Log.d("SecureChat", "📦 Reconstructed " + (pos / 64 + (pos % 64 > 0 ? 1 : 0)) + " base64 lines");
                Log.d("SecureChat", "📦 Checksum line: " + checksumLine);
                
                validateKeyFormat(result);
                
                return result;
                
            } else if (compressedData.startsWith("ULTRA:")) {
                
                String keyOnly = compressedData.substring(6); 
                
                Log.d("SecureChat", "📦 Decompressing ULTRA format, key length: " + keyOnly.length());
                
                String[] parts = keyOnly.split("\\|", 2);
                String base64Data = parts[0];
                String checksumLine = parts.length > 1 ? parts[1] : "";
                
                StringBuilder reconstructed = new StringBuilder();
                reconstructed.append("-----BEGIN PGP PUBLIC KEY BLOCK-----\n");
                reconstructed.append("Version: BCPG v1.70\n");
                reconstructed.append("\n");
                
                int pos = 0;
                while (pos < base64Data.length()) {
                    int end = Math.min(pos + 64, base64Data.length());
                    String line = base64Data.substring(pos, end);
                    reconstructed.append(line).append("\n");
                    pos = end;
                }
                
                if (!checksumLine.isEmpty()) {
                    reconstructed.append(checksumLine).append("\n");
                    Log.d("SecureChat", "📦 ULTRA format includes checksum: " + checksumLine);
                } else {
                    Log.d("SecureChat", "⚠️ WARNING: ULTRA format has no checksum - key may be less reliable");
                }
                
                reconstructed.append("-----END PGP PUBLIC KEY BLOCK-----\n");
                
                Log.d("SecureChat", "📦 Decompressed ULTRA format successfully");
                return reconstructed.toString();
                
            } else {
                
                Log.d("SecureChat", "📦 No compression detected, using original data");
                return compressedData;
            }
            
        } catch (Exception e) {
            Log.e("SecureChat", "Decompression failed, using original: " + e.getMessage());
            return compressedData;
        }
    }
    
    private void validateKeyFormat(String keyData) {
        try {
            String[] lines = keyData.split("\n");
            int base64LineCount = 0;
            boolean foundChecksum = false;
            
            boolean inKeyData = false;
            for (String line : lines) {
                line = line.trim();
                if (line.startsWith("-----BEGIN PGP PUBLIC KEY BLOCK-----")) {
                    inKeyData = true;
                    continue;
                }
                if (line.startsWith("-----END PGP PUBLIC KEY BLOCK-----")) {
                    break;
                }
                if (inKeyData && !line.isEmpty() && !line.startsWith("Version:") && !line.startsWith("Comment:")) {
                    if (line.startsWith("=")) {
                        foundChecksum = true;
                        Log.d("SecureChat", "✅ Found checksum line: " + line);
                    } else {
                        base64LineCount++;
                        if (line.length() > 64) {
                            Log.w("SecureChat", "⚠️ Line " + base64LineCount + " is too long: " + line.length() + " chars");
                        }
                    }
                }
            }
            
            Log.d("SecureChat", "📊 Key validation: " + base64LineCount + " base64 lines, checksum: " + foundChecksum);
            
        } catch (Exception e) {
            Log.e("SecureChat", "Key validation failed: " + e.getMessage());
        }
    }
    
    private String analyzeKeyStructure(String keyData) {
        StringBuilder analysis = new StringBuilder();
        try {
            String[] lines = keyData.split("\n");
            analysis.append("Total lines: ").append(lines.length).append("\n");
            
            boolean hasBegin = false;
            boolean hasEnd = false;
            boolean hasVersion = false;
            boolean hasEmptyLine = false;
            int base64Lines = 0;
            int checksumLines = 0;
            int longLines = 0;
            
            boolean inKeyData = false;
            for (int i = 0; i < lines.length; i++) {
                String line = lines[i].trim();
                
                if (line.startsWith("-----BEGIN PGP PUBLIC KEY BLOCK-----")) {
                    hasBegin = true;
                    inKeyData = true;
                    analysis.append("✅ BEGIN header found at line ").append(i + 1).append("\n");
                } else if (line.startsWith("-----END PGP PUBLIC KEY BLOCK-----")) {
                    hasEnd = true;
                    analysis.append("✅ END header found at line ").append(i + 1).append("\n");
                    break;
                } else if (line.startsWith("Version:")) {
                    hasVersion = true;
                    analysis.append("✅ Version line: ").append(line).append("\n");
                } else if (line.isEmpty() && inKeyData) {
                    hasEmptyLine = true;
                } else if (inKeyData && !line.startsWith("Comment:")) {
                    if (line.startsWith("=")) {
                        checksumLines++;
                        analysis.append("✅ Checksum line: ").append(line).append("\n");
                    } else {
                        base64Lines++;
                        if (line.length() > 64) {
                            longLines++;
                            analysis.append("⚠️ Long line ").append(base64Lines).append(": ").append(line.length()).append(" chars\n");
                        }
                    }
                }
            }
            
            analysis.append("\nSummary:\n");
            analysis.append("- Has BEGIN: ").append(hasBegin).append("\n");
            analysis.append("- Has END: ").append(hasEnd).append("\n");
            analysis.append("- Has Version: ").append(hasVersion).append("\n");
            analysis.append("- Has empty line: ").append(hasEmptyLine).append("\n");
            analysis.append("- Base64 lines: ").append(base64Lines).append("\n");
            analysis.append("- Checksum lines: ").append(checksumLines).append("\n");
            analysis.append("- Lines > 64 chars: ").append(longLines).append("\n");
            
            if (!hasBegin || !hasEnd) {
                analysis.append("❌ Missing required headers\n");
            }
            if (base64Lines == 0) {
                analysis.append("❌ No base64 data found\n");
            }
            if (checksumLines == 0) {
                analysis.append("⚠️ No checksum found\n");
            }
            
        } catch (Exception e) {
            analysis.append("Error analyzing key: ").append(e.getMessage());
        }
        
        return analysis.toString();
    }

    private void showKeyInfo() {
        new Thread(() -> {
            try {
                String pubKey = PGPKeyManager.getPublicKey(this);
                String privKey = PGPKeyManager.getPrivateKey(this);
                
                String analysis = analyzeKeyStructure(pubKey);
                
                String info = "🔑 KEY STORAGE INFO:\n\n" +
                             "📁 Storage Location: /data/data/com.nullborn.calculator/files/\n" +
                             "📄 Public Key File: public_key.asc\n" +
                             "📄 Private Key File: private_key.asc\n\n" +
                             "📏 Public Key Length: " + (pubKey != null ? pubKey.length() : "null") + " chars\n" +
                             "📏 Private Key Length: " + (privKey != null ? privKey.length() : "null") + " chars\n\n" +
                             "📊 PUBLIC KEY ANALYSIS:\n" + analysis + "\n\n" +
                             "🔤 First 200 chars of public key:\n" + 
                             (pubKey != null ? pubKey.substring(0, Math.min(200, pubKey.length())) : "null");
                
                runOnUiThread(() -> {
                    new AlertDialog.Builder(this)
                        .setTitle("🔑 Key Information")
                        .setMessage(info)
                        .setPositiveButton("OK", null)
                        .setNeutralButton("Copy Public Key", (dialog, which) -> {
                            if (pubKey != null) {
                                android.content.ClipboardManager clipboard = 
                                    (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                                android.content.ClipData clip = 
                                    android.content.ClipData.newPlainText("PGP Public Key", pubKey);
                                clipboard.setPrimaryClip(clip);
                                Toast.makeText(this, "Public key copied to clipboard", Toast.LENGTH_SHORT).show();
                            }
                        })
                        .show();
                });
                
            } catch (Exception e) {
                runOnUiThread(() -> {
                    new AlertDialog.Builder(this)
                        .setTitle("❌ Error Reading Keys")
                        .setMessage("Failed to read key information:\n" + e.getMessage())
                        .setPositiveButton("OK", null)
                        .show();
                });
            }
        }).start();
    }

    private void appendToChat(String msg) {
        runOnUiThread(() -> {
            if (chatDisplay != null) {
                chatDisplay.append(msg + "\n");
                
                chatDisplay.post(() -> {
                    if (chatDisplay.getLayout() != null) {
                        int scrollAmount = chatDisplay.getLayout().getLineTop(chatDisplay.getLineCount()) - chatDisplay.getHeight();
                        chatDisplay.scrollTo(0, Math.max(scrollAmount, 0));
                    }
                });
            }
        });
    }
}