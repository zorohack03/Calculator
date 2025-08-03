package com.nullborn.calculator;

import android.content.Context;
import android.util.Log;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.security.Security;

import org.bouncycastle.openpgp.*;
import org.bouncycastle.jce.provider.BouncyCastleProvider;

public class PGPHelper {
    private static final String TAG = "PGPHelper";

    static {
        Security.addProvider(new BouncyCastleProvider());
    }

    public static String encrypt(String message, String publicKeyArmored) throws Exception {
        if (message == null || message.trim().isEmpty()) {
            throw new IllegalArgumentException("Message cannot be empty");
        }
        
        if (publicKeyArmored == null || publicKeyArmored.trim().isEmpty()) {
            throw new IllegalArgumentException("Public key is null or empty");
        }

        try {
            Log.d(TAG, "Original public key length: " + publicKeyArmored.length());
            Log.d(TAG, "Public key starts with: " + publicKeyArmored.substring(0, Math.min(50, publicKeyArmored.length())));
            
            
            String normalizedKey = publicKeyArmored.trim();
            
            
            normalizedKey = normalizedKey.replaceAll("\\r\\n", "\n").replaceAll("\\r", "\n");
            
            
            if (!normalizedKey.startsWith("-----BEGIN PGP PUBLIC KEY BLOCK-----")) {
                if (normalizedKey.contains("BEGIN PGP PUBLIC KEY BLOCK")) {
                    
                    int startIndex = normalizedKey.indexOf("-----BEGIN PGP PUBLIC KEY BLOCK-----");
                    if (startIndex >= 0) {
                        normalizedKey = normalizedKey.substring(startIndex);
                    }
                } else {
                    throw new Exception("Invalid public key format: missing BEGIN header");
                }
            }
            
            if (!normalizedKey.endsWith("-----END PGP PUBLIC KEY BLOCK-----")) {
                if (normalizedKey.contains("END PGP PUBLIC KEY BLOCK")) {
                    
                    int endIndex = normalizedKey.indexOf("-----END PGP PUBLIC KEY BLOCK-----");
                    if (endIndex >= 0) {
                        normalizedKey = normalizedKey.substring(0, endIndex + "-----END PGP PUBLIC KEY BLOCK-----".length());
                    }
                } else {
                        
                    if (!normalizedKey.trim().endsWith("=")) {
                        normalizedKey = normalizedKey.trim() + "\n-----END PGP PUBLIC KEY BLOCK-----";
                    } else {
                        normalizedKey = normalizedKey.trim() + "\n-----END PGP PUBLIC KEY BLOCK-----";
                    }
                    Log.d(TAG, "Added missing END header to key");
                }
            }
            
            
            if (!normalizedKey.contains("-----BEGIN PGP PUBLIC KEY BLOCK-----") || 
                !normalizedKey.contains("-----END PGP PUBLIC KEY BLOCK-----")) {
                throw new Exception("Invalid public key format: malformed armor");
            }
            
            Log.d(TAG, "Normalized key length: " + normalizedKey.length());
            Log.d(TAG, "Attempting to encrypt message with normalized key");
            
            String encrypted = PGPUtils.encryptMessage(normalizedKey, message);
            
            if (encrypted == null || encrypted.trim().isEmpty()) {
                throw new Exception("Encryption returned null or empty result");
            }
            
            return encrypted;
            
        } catch (Exception e) {
            Log.e(TAG, "Encryption failed: " + e.getMessage(), e);
            
            
            if (e.getMessage().contains("No valid encryption key found")) {
                throw new Exception("Invalid public key: The scanned key is not a valid PGP public key or is corrupted", e);
            } else if (e.getMessage().contains("Invalid public key format")) {
                throw new Exception("Key format error: " + e.getMessage(), e);
            } else {
                throw new Exception("Failed to encrypt message: " + e.getMessage(), e);
            }
        }
    }

    public static String decrypt(Context ctx, String encryptedMessage) {
        if (encryptedMessage == null || encryptedMessage.trim().isEmpty()) {
            Log.e(TAG, "Encrypted message is null or empty");
            return "Error: No message to decrypt";
        }

        try {
            String privateKeyArmored = PGPKeyManager.getPrivateKey(ctx);
            if (privateKeyArmored == null || privateKeyArmored.trim().isEmpty()) {
                throw new Exception("Private key not found or invalid");
            }
            

            String normalizedKey = privateKeyArmored.trim();
            if (!normalizedKey.startsWith("-----BEGIN PGP PRIVATE KEY BLOCK-----")) {
                normalizedKey = "-----BEGIN PGP PRIVATE KEY BLOCK-----\n" + normalizedKey;
            }
            if (!normalizedKey.endsWith("-----END PGP PRIVATE KEY BLOCK-----")) {
                normalizedKey = normalizedKey + "\n-----END PGP PRIVATE KEY BLOCK-----";
            }
            
            Log.d(TAG, "Attempting to decrypt message");
            String decrypted = PGPUtils.decryptMessage(normalizedKey, encryptedMessage, "");
            
            if (decrypted == null || decrypted.trim().isEmpty()) {
                throw new Exception("Decryption returned null or empty result");
            }
            
            return decrypted;
            
        } catch (Exception e) {
            Log.e(TAG, "Decryption failed: " + e.getMessage(), e);
            return null;
        }
    }
}
