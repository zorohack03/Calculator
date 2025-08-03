package com.nullborn.calculator;

import android.content.Context;
import android.os.Build;
import android.util.Log;

import org.bouncycastle.bcpg.ArmoredOutputStream;
import org.bouncycastle.bcpg.CompressionAlgorithmTags;
import org.bouncycastle.bcpg.HashAlgorithmTags;
import org.bouncycastle.bcpg.SymmetricKeyAlgorithmTags;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.openpgp.*;
import org.bouncycastle.openpgp.operator.PBESecretKeyEncryptor;
import org.bouncycastle.openpgp.operator.PGPDigestCalculator;
import org.bouncycastle.openpgp.operator.jcajce.*;

import java.io.*;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.RSAKeyGenParameterSpec;
import java.util.Date;
import java.util.Iterator;
import java.util.logging.Level;
import java.util.logging.Logger;

public class PGPKeyManager {
    private static final String TAG = "PGPKeyManager";
    private static final int RSA_KEY_SIZE = 2048;
    private static final String BC = BouncyCastleProvider.PROVIDER_NAME;
    private static volatile boolean isProviderAdded = false;

    private static final String PUBLIC_KEY_FILE = "public_key.asc";
    private static final String PRIVATE_KEY_FILE = "private_key.asc";

    public static synchronized void initializeProvider() {
        if (!isProviderAdded) {
            try {
                Security.removeProvider(BC);
                Security.addProvider(new BouncyCastleProvider());
                isProviderAdded = true;
                Log.d(TAG, "BouncyCastle provider initialized successfully");
            } catch (Exception e) {
                Log.e(TAG, "Failed to initialize BouncyCastle provider", e);
                throw new RuntimeException("Failed to initialize security provider", e);
            }
        }
    }

    public static void ensureKeysExist(Context context) throws Exception {
        File pubFile = new File(context.getFilesDir(), PUBLIC_KEY_FILE);
        File privFile = new File(context.getFilesDir(), PRIVATE_KEY_FILE);

        if (!pubFile.exists() || !privFile.exists()) {
            Log.d(TAG, "Generating new PGP key pair...");
            generateKeyPair(context);
        } else {
            Log.d(TAG, "PGP keys already exist, skipping generation");
            try {
                String pubKey = getPublicKey(context);
                if (pubKey == null || pubKey.trim().isEmpty() || !pubKey.contains("BEGIN PGP PUBLIC KEY BLOCK")) {
                    Log.w(TAG, "Public key appears corrupted, regenerating...");
                    generateKeyPair(context);
                }
            } catch (Exception e) {
                Log.w(TAG, "Error reading existing keys, regenerating...", e);
                generateKeyPair(context);
            }
        }
    }

    public static void forceRegenerateKeys(Context context) throws Exception {
        Log.d(TAG, "Force regenerating PGP key pair...");
        File pubFile = new File(context.getFilesDir(), PUBLIC_KEY_FILE);
        File privFile = new File(context.getFilesDir(), PRIVATE_KEY_FILE);
        
        if (pubFile.exists()) pubFile.delete();
        if (privFile.exists()) privFile.delete();
        
        generateKeyPair(context);
    }

    public static void generateKeyPair(Context context) throws Exception {
        Log.d(TAG, "Starting key pair generation");
        long startTime = System.currentTimeMillis();

        try {
            initializeProvider();

            KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA", BC);
            kpg.initialize(RSA_KEY_SIZE, new SecureRandom());

            Log.d(TAG, "Generating RSA key pair...");
            KeyPair kp = kpg.generateKeyPair();
            Log.d(TAG, "Key pair generated in " + (System.currentTimeMillis() - startTime) + "ms");
            PGPDigestCalculator sha1Calc = new JcaPGPDigestCalculatorProviderBuilder()
                    .setProvider(BC)
                    .build()
                    .get(HashAlgorithmTags.SHA1);

            PGPKeyPair rsaKeyPair = new JcaPGPKeyPair(
                    PGPPublicKey.RSA_GENERAL,
                    kp,
                    new Date()
            );

            Log.d(TAG, "Creating key ring generator...");

            PGPKeyRingGenerator keyRingGen = new PGPKeyRingGenerator(
                    PGPSignature.POSITIVE_CERTIFICATION,
                    rsaKeyPair,
                    "user@android.local", 
                    sha1Calc,
                    null, 
                    null, 
                    new JcaPGPContentSignerBuilder(
                            rsaKeyPair.getPublicKey().getAlgorithm(),
                            HashAlgorithmTags.SHA1
                    ).setProvider(BC),
                    new JcePBESecretKeyEncryptorBuilder(
                            SymmetricKeyAlgorithmTags.AES_128,
                            sha1Calc
                    ).setProvider(BC).build("".toCharArray()) 
            );

            Log.d(TAG, "Generating key rings...");
            PGPPublicKeyRing publicKeyRing = keyRingGen.generatePublicKeyRing();
            PGPSecretKeyRing secretKeyRing = keyRingGen.generateSecretKeyRing();
            Log.d(TAG, "Saving keys to files...");
            saveArmoredKeyToFile(context, "public_key.asc", publicKeyRing);
            saveArmoredKeyToFile(context, "private_key.asc", secretKeyRing);

            Log.d(TAG, "Key generation completed successfully in " +
                    (System.currentTimeMillis() - startTime) + "ms");

        } catch (Exception e) {
            Log.e(TAG, "Key generation failed", e);
            try {
                Log.d(TAG, "Attempting fallback key generation with smaller key size...");
                generateFallbackKeyPair(context);
            } catch (Exception fallbackError) {
                Log.e(TAG, "Fallback key generation also failed", fallbackError);
                throw new Exception("Both primary and fallback key generation failed: " + e.getMessage(), e);
            }
        }
    }

    private static void generateFallbackKeyPair(Context context) throws Exception {
        Log.d(TAG, "Starting fallback PGP key pair generation with 1024-bit keys");
        
        try {
            initializeProvider();
            
            KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA", BC);
            kpg.initialize(1024, new SecureRandom()); 
            KeyPair kp = kpg.generateKeyPair();
            
            
            PGPDigestCalculator sha1Calc = new JcaPGPDigestCalculatorProviderBuilder()
                    .setProvider(BC)
                    .build()
                    .get(HashAlgorithmTags.SHA1);

            PGPKeyPair rsaKeyPair = new JcaPGPKeyPair(
                    PGPPublicKey.RSA_GENERAL,
                    kp,
                    new Date()
            );

            PGPKeyRingGenerator keyRingGen = new PGPKeyRingGenerator(
                    PGPSignature.POSITIVE_CERTIFICATION,
                    rsaKeyPair,
                    "fallback@android.local",
                    sha1Calc,
                    null,
                    null,
                    new JcaPGPContentSignerBuilder(
                            rsaKeyPair.getPublicKey().getAlgorithm(),
                            HashAlgorithmTags.SHA1
                    ).setProvider(BC),
                    new JcePBESecretKeyEncryptorBuilder(
                            SymmetricKeyAlgorithmTags.AES_128,
                            sha1Calc
                    ).setProvider(BC).build("".toCharArray())
            );

            PGPPublicKeyRing publicKeyRing = keyRingGen.generatePublicKeyRing();
            PGPSecretKeyRing secretKeyRing = keyRingGen.generateSecretKeyRing();

            saveArmoredKeyToFile(context, "public_key.asc", publicKeyRing);
            saveArmoredKeyToFile(context, "private_key.asc", secretKeyRing);
            
            Log.d(TAG, "Fallback PGP key generation completed successfully");
            
        } catch (Exception e) {
            Log.e(TAG, "Fallback PGP key generation failed", e);
            throw e;
        }
    }

    public static String getPublicKey(Context ctx) throws IOException {
        return readKey(ctx, PUBLIC_KEY_FILE);
    }

    public static String getPrivateKey(Context ctx) throws IOException {
        return readKey(ctx, PRIVATE_KEY_FILE);
    }

    private static String readKey(Context ctx, String filename) throws IOException {
        Log.d(TAG, "📖 Reading key from: " + filename);
        File file = new File(ctx.getFilesDir(), filename); 
        try (FileInputStream fis = new FileInputStream(file);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[1024];
            int read;
            while ((read = fis.read(buf)) != -1) {
                bos.write(buf, 0, read);
            }
            String key = bos.toString("UTF-8");
            Log.d(TAG, "📖 Key read successfully from " + file.getAbsolutePath() + ", length: " + key.length());
            Log.d(TAG, "📖 Key starts with: " + key.substring(0, Math.min(50, key.length())));
            Log.d(TAG, "📖 Key ends with: " + key.substring(Math.max(0, key.length() - 50)));
            Log.d(TAG, "📖 Contains BEGIN: " + key.contains("BEGIN PGP PUBLIC KEY BLOCK"));
            Log.d(TAG, "📖 Contains END: " + key.contains("END PGP PUBLIC KEY BLOCK"));
            return key;
        } catch (FileNotFoundException e) {
            Log.e(TAG, "Key file not found: " + file.getAbsolutePath(), e);
            throw e;
        } catch (IOException e) {
            Log.e(TAG, "Error reading key file: " + file.getAbsolutePath(), e);
            throw e;
        }
    }
    private static void saveArmoredKeyToFile(Context context, String filename, Object keyRing) throws IOException {
        Log.d(TAG, "Saving armored key to: " + filename);
        File file = new File(context.getFilesDir(), filename); 
        FileOutputStream fos = null;
        ArmoredOutputStream armoredOut = null;
        try {
            fos = new FileOutputStream(file);
            armoredOut = new ArmoredOutputStream(fos);
            if (keyRing instanceof PGPPublicKeyRing) {
                ((PGPPublicKeyRing) keyRing).encode(armoredOut);
                Log.d(TAG, "Encoded PGPPublicKeyRing to armored output");
            } else if (keyRing instanceof PGPSecretKeyRing) {
                ((PGPSecretKeyRing) keyRing).encode(armoredOut);
                Log.d(TAG, "Encoded PGPSecretKeyRing to armored output");
            } else {
                throw new IllegalArgumentException("Invalid key ring type");
            }
            armoredOut.close();
            armoredOut = null;
            fos.close();
            fos = null;
            Log.d(TAG, "Successfully saved armored key: " + file.getAbsolutePath());
            try {
                String savedKey = readKey(context, filename);
                Log.d(TAG, "✅ Verification: Saved key length: " + savedKey.length());
                Log.d(TAG, "✅ Verification: Contains BEGIN: " + savedKey.contains("BEGIN PGP"));
                Log.d(TAG, "✅ Verification: Contains END: " + savedKey.contains("END PGP"));
                if (savedKey.length() < 100) {
                    Log.e(TAG, "❌ WARNING: Saved key is suspiciously short!");
                    Log.e(TAG, "❌ Key content: " + savedKey);
                }
            } catch (Exception verifyError) {
                Log.e(TAG, "❌ Failed to verify saved key: " + verifyError.getMessage());
            }
        } catch (IOException e) {
            Log.e(TAG, "Failed to save armored key: " + file.getAbsolutePath(), e);
            throw e;
        } finally {
            if (armoredOut != null) {
                try {
                    armoredOut.close();
                } catch (IOException e) {
                    Log.e(TAG, "Error closing ArmoredOutputStream", e);
                }
            }
            if (fos != null) {
                try {
                    fos.close();
                } catch (IOException e) {
                    Log.e(TAG, "Error closing FileOutputStream", e);
                }
            }
        }
    }

    private static void saveKeyToFile(Context context, String filename, byte[] data) throws IOException {
        File dir = context.getFilesDir();
        File tmp = File.createTempFile("tmp_" + filename, null, dir);
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(data);
            fos.flush();
        }
        File target = new File(dir, filename);
        if (target.exists() && !target.delete()) {
            try (FileOutputStream fos = new FileOutputStream(target, false)) {
                fos.write(data);
                fos.flush();
            }
            return;
        }
        if (!tmp.renameTo(target)) {
            try (FileInputStream in = new FileInputStream(tmp);
                 FileOutputStream out = new FileOutputStream(target)) {
                byte[] buf = new byte[4096];
                int len;
                while ((len = in.read(buf)) != -1) {
                    out.write(buf, 0, len);
                }
            }
            tmp.delete();
        }
    }
}
