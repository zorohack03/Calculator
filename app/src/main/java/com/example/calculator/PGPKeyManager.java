package com.example.calculator;

import android.content.Context;

import org.bouncycastle.bcpg.ArmoredOutputStream;
import org.bouncycastle.bcpg.HashAlgorithmTags;
import org.bouncycastle.openpgp.*;
import org.bouncycastle.openpgp.operator.PGPDigestCalculator;
import org.bouncycastle.openpgp.operator.jcajce.*;

import java.io.*;
import java.security.*;
import java.util.Date;

public class PGPKeyManager {

    private static final String PUBLIC_KEY_FILE = "public_key.asc";
    private static final String PRIVATE_KEY_FILE = "private_key.asc";

    public static void ensureKeysExist(Context context) throws Exception {
        File pubFile = new File(context.getFilesDir(), PUBLIC_KEY_FILE);
        File privFile = new File(context.getFilesDir(), PRIVATE_KEY_FILE);

        if (!pubFile.exists() || !privFile.exists()) {
            KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA", "BC");
            kpg.initialize(2048);
            KeyPair kp = kpg.generateKeyPair();

            PGPKeyPair pgpKeyPair = new JcaPGPKeyPair(PGPPublicKey.RSA_GENERAL, kp, new Date());
            PGPDigestCalculator sha1Calc = new JcaPGPDigestCalculatorProviderBuilder().build().get(HashAlgorithmTags.SHA1);

            PGPKeyRingGenerator keyRingGen = new PGPKeyRingGenerator(
                    PGPSignature.POSITIVE_CERTIFICATION,
                    pgpKeyPair,
                    "user@example.com", // change if needed
                    sha1Calc,
                    null, null,
                    new JcaPGPContentSignerBuilder(PGPPublicKey.RSA_GENERAL, HashAlgorithmTags.SHA1),
                    new JcePBESecretKeyEncryptorBuilder(PGPEncryptedData.AES_256, sha1Calc).setProvider("BC").build("".toCharArray())  // no passphrase
            );

            // Save public key
            try (ArmoredOutputStream pubOut = new ArmoredOutputStream(context.openFileOutput(PUBLIC_KEY_FILE, Context.MODE_PRIVATE))) {
                keyRingGen.generatePublicKeyRing().encode(pubOut);
            }

            // Save private key
            try (ArmoredOutputStream secOut = new ArmoredOutputStream(context.openFileOutput(PRIVATE_KEY_FILE, Context.MODE_PRIVATE))) {
                keyRingGen.generateSecretKeyRing().encode(secOut);
            }
        }
    }

    public static String getPublicKey(Context ctx) throws IOException {
        return readKey(ctx, PUBLIC_KEY_FILE);
    }

    public static String getPrivateKey(Context ctx) throws IOException {
        return readKey(ctx, PRIVATE_KEY_FILE);
    }

    private static String readKey(Context ctx, String filename) throws IOException {
        FileInputStream fis = ctx.openFileInput(filename);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[1024];
        int read;
        while ((read = fis.read(buf)) != -1) bos.write(buf, 0, read);
        fis.close();
        return bos.toString("UTF-8");
    }
}
