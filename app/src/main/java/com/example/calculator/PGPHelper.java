// PGPHelper.java
package com.example.calculator;

import android.content.Context;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.security.Security;

import org.bouncycastle.openpgp.*;
import org.bouncycastle.jce.provider.BouncyCastleProvider;

public class PGPHelper {

    static {
        Security.addProvider(new BouncyCastleProvider());
    }

    public static String encrypt(String message, String publicKeyArmored) throws Exception {
        // TODO: implement PGP encryption using BouncyCastle
        return PGPUtils.encryptMessage(publicKeyArmored, message);
    }

    public static String decrypt(Context ctx, String encryptedMessage) throws Exception {
        String privateKeyArmored = PGPKeyManager.getPrivateKey(ctx);
        String passphrase = ""; // if you used one
        return PGPUtils.decryptMessage(privateKeyArmored, encryptedMessage, passphrase);
    }
}
