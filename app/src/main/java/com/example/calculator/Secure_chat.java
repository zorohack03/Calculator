package com.example.calculator;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.RelativeLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;


import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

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
import android.net.wifi.WifiManager;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;


public class Secure_chat extends AppCompatActivity {

    ImageButton buttonGenerateQR, buttonScanQR;
    ImageButton calcButton;
    ImageView qrImageView;
    Spinner contactSelector;
    EditText messageInput;
    ImageButton sendButton;
    TextView chatDisplay;
    Map<String, String> contactMap = new HashMap<>();
// To display the generated QR

    @SuppressLint("MissingInflatedId")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_secure_chat);
        try {
            PGPKeyManager.ensureKeysExist(this); // 🔐 ensure one-time generation
        } catch (Exception e) {
            Toast.makeText(this, "Key generation failed", Toast.LENGTH_SHORT).show();
            e.printStackTrace();
        }
        buttonGenerateQR = findViewById(R.id.qrcode);
        buttonScanQR = findViewById(R.id.scanner);
        calcButton = findViewById(R.id.calc);
        qrImageView = findViewById(R.id.qrImageView);
        RelativeLayout rootLayout = findViewById(R.id.rootLayout);
        contactSelector = findViewById(R.id.contactSelector);
        messageInput = findViewById(R.id.messageInput);
        sendButton = findViewById(R.id.sendButton);
        chatDisplay = findViewById(R.id.chatDisplay);



        loadContacts();

        sendButton.setOnClickListener(v -> sendMessage());
        new Thread(this::listenForMessages).start(); // Background listener


        qrImageView.setVisibility(View.GONE);

// Tap outside to hide QR image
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
            return false; // Let other events still happen
        });




        calcButton.setOnClickListener(v -> {
            Intent intent = new Intent(Secure_chat.this, MainActivity.class);
            startActivity(intent);
        });

        buttonGenerateQR.setOnClickListener(v -> {
            try {
                String pubKey = PGPKeyManager.getPublicKey(this);
                generateQRCode(pubKey);
                qrImageView.setVisibility(View.VISIBLE);  // ✅ Only show when QR is generated
            } catch (IOException e) {
                Toast.makeText(this, "Failed to get public key", Toast.LENGTH_SHORT).show();
                e.printStackTrace();
            }
        });


        buttonScanQR.setOnClickListener(v -> {
            IntentIntegrator integrator = new IntentIntegrator(Secure_chat.this);
            integrator.setPrompt("Scan a QR Code");
            integrator.setBeepEnabled(true);
            integrator.setOrientationLocked(false);
            integrator.initiateScan();
        });
    }

    private void generateQRCode(String text) {
        QRCodeWriter writer = new QRCodeWriter();
        try {
            int size = 500;
            Bitmap bitmap = toBitmap(writer.encode(text, BarcodeFormat.QR_CODE, size, size));
            qrImageView.setImageBitmap(bitmap); // Optional if you want to show it
        } catch (WriterException e) {
            Toast.makeText(this, "QR Generation failed", Toast.LENGTH_SHORT).show();
        }
    }

    private Bitmap toBitmap(com.google.zxing.common.BitMatrix matrix) {
        int width = matrix.getWidth();
        int height = matrix.getHeight();
        Bitmap bmp = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565);
        for (int x = 0; x < width; x++)
            for (int y = 0; y < height; y++)
                bmp.setPixel(x, y, matrix.get(x, y) ? 0xFF000000 : 0xFFFFFFFF);
        return bmp;
    }


    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        IntentResult result = IntentIntegrator.parseActivityResult(requestCode, resultCode, data);
        if (result != null && result.getContents() != null) {
            String scannedData = result.getContents();
            saveScannedKeyWithName(scannedData);  // ✅ Save instead of showing
        } else {
            super.onActivityResult(requestCode, resultCode, data);
        }
    }

    private void saveScannedKeyWithName(String keyData) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Enter Contact Name");

        final EditText input = new EditText(this);
        builder.setView(input);

        builder.setPositiveButton("Save", (dialog, which) -> {
            String name = input.getText().toString();
            try {
                FileOutputStream fos = openFileOutput("contacts.txt", MODE_APPEND);
                fos.write((name + "|||" + keyData + "\n").getBytes());
                fos.close();
                Toast.makeText(this, "Contact saved", Toast.LENGTH_SHORT).show();
                loadContactsIntoSpinner(); // refresh UI
            } catch (IOException e) {
                e.printStackTrace();
            }
        });

        builder.setNegativeButton("Cancel", (dialog, which) -> dialog.cancel());
        builder.show();
    }

    private void loadContactsIntoSpinner() {
        Spinner contactSpinner = findViewById(R.id.contactSelector);
        List<String> names = new ArrayList<>();
        try {
            BufferedReader reader = new BufferedReader(new InputStreamReader(openFileInput("contacts.txt")));
            String line;
            while ((line = reader.readLine()) != null) {
                String[] parts = line.split("\\|\\|\\|");
                if (parts.length == 2) names.add(parts[0]);
            }
            reader.close();
        } catch (IOException e) {
            e.printStackTrace();
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        contactSpinner.setAdapter(adapter);
    }

    private void loadContacts() {
        try {
            BufferedReader reader = new BufferedReader(new InputStreamReader(openFileInput("contacts.txt")));
            List<String> names = new ArrayList<>();
            String line;
            while ((line = reader.readLine()) != null) {
                String[] parts = line.split("\\|\\|\\|", 2);  // Fix this

                if (parts.length == 2) {
                    contactMap.put(parts[0], parts[1]);
                    names.add(parts[0]);
                }
            }
            reader.close();
            ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, names);
            contactSelector.setAdapter(adapter);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void sendMessage() {
        String message = messageInput.getText().toString();
        String selectedName = contactSelector.getSelectedItem().toString();
        String recipientPublicKey = contactMap.get(selectedName);
        Toast.makeText(this, "Encrypting for " + selectedName, Toast.LENGTH_SHORT).show();

        try {
            String encrypted = PGPHelper.encrypt(message, recipientPublicKey);
            Toast.makeText(this, "Encrypted: " + encrypted, Toast.LENGTH_SHORT).show();
            if (encrypted == null || encrypted.isEmpty()) {
                Toast.makeText(this, "Encryption failed", Toast.LENGTH_SHORT).show();
                return;
            }

            DatagramSocket socket = new DatagramSocket();
            InetAddress address = InetAddress.getByName("255.255.255.255"); // broadcast
            byte[] data = encrypted.getBytes();
            DatagramPacket packet = new DatagramPacket(data, data.length, address, 8888);
            socket.send(packet);
            socket.close();
            appendToChat("Me: " + message);
            Toast.makeText(this, "Message Sent", Toast.LENGTH_SHORT).show();
            messageInput.setText("");
        } catch (Exception e) {
            e.printStackTrace();
            runOnUiThread(() -> {
                Toast.makeText(this, "Encryption error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                chatDisplay.append("Error: " + e.getMessage() + "\n");
            });

        }
    }
    private void listenForMessages() {
        try {
            WifiManager wifi = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            WifiManager.MulticastLock lock = wifi.createMulticastLock("pgp_chat_lock");
            lock.setReferenceCounted(true);
            lock.acquire(); // 🔐 Acquire lock to receive broadcast packets

            DatagramSocket socket = new DatagramSocket(8888);
            byte[] buf = new byte[2048];
            DatagramPacket packet = new DatagramPacket(buf, buf.length);
            while (true) {
                socket.receive(packet);
                String encrypted = new String(packet.getData(), 0, packet.getLength());
                String decrypted = PGPHelper.decrypt(this, encrypted);
                runOnUiThread(() -> appendToChat("Friend: " + decrypted));
            }
            // You may release the lock if exiting
            // lock.release();
        } catch (Exception e) {
            e.printStackTrace();

        }
    }

    private void appendToChat(String msg) {
        chatDisplay.append(msg + "\n");
    }





}




