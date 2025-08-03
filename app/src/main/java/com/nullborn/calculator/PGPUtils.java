package com.nullborn.calculator;

import android.util.Log;

import org.bouncycastle.bcpg.ArmoredInputStream;
import org.bouncycastle.openpgp.*;
import org.bouncycastle.openpgp.operator.bc.*;
import org.bouncycastle.bcpg.ArmoredOutputStream;
import org.bouncycastle.util.encoders.Hex;

import java.io.*;
import java.security.Security;
import java.util.Date;
import java.util.Iterator;

public class PGPUtils {

    static {
        Security.addProvider(new org.bouncycastle.jce.provider.BouncyCastleProvider());
    }

    public static String encryptMessage(String publicKeyArmored, String message) throws Exception {
        if (publicKeyArmored == null || publicKeyArmored.trim().isEmpty()) {
            throw new IllegalArgumentException("Public key is null or empty");
        }
        
        String normalizedKey = publicKeyArmored.trim();
        if (!normalizedKey.startsWith("-----BEGIN PGP PUBLIC KEY BLOCK-----")) {
            normalizedKey = "-----BEGIN PGP PUBLIC KEY BLOCK-----\n" + normalizedKey;
        }
        if (!normalizedKey.endsWith("-----END PGP PUBLIC KEY BLOCK-----")) {
            normalizedKey = normalizedKey + "\n-----END PGP PUBLIC KEY BLOCK-----";
        }
        
        Log.d("PGPUtils", "Encrypting with key: " + normalizedKey.substring(0, 30) + "...");
        
        InputStream keyIn = new ByteArrayInputStream(normalizedKey.getBytes("UTF-8"));
        PGPPublicKey pubKey = readPublicKey(keyIn);
        
        if (pubKey == null) {
            throw new PGPException("No valid public key found in the provided key data");
        }

        ByteArrayOutputStream encOut = new ByteArrayOutputStream();
        ArmoredOutputStream armoredOut = new ArmoredOutputStream(encOut);

        ByteArrayOutputStream literalData = new ByteArrayOutputStream();
        PGPLiteralDataGenerator lGen = new PGPLiteralDataGenerator();
        OutputStream pOut = lGen.open(literalData, PGPLiteralData.BINARY, PGPLiteralData.CONSOLE, message.getBytes().length, new Date());
        pOut.write(message.getBytes());
        pOut.close();

        PGPEncryptedDataGenerator encGen = new PGPEncryptedDataGenerator(
                new BcPGPDataEncryptorBuilder(PGPEncryptedData.CAST5).setWithIntegrityPacket(true)
        );
        encGen.addMethod(new BcPublicKeyKeyEncryptionMethodGenerator(pubKey));

        byte[] bytes = literalData.toByteArray();
        OutputStream cOut = encGen.open(armoredOut, bytes.length);
        cOut.write(bytes);
        cOut.close();
        armoredOut.close();

        return encOut.toString();
    }

    public static String decryptMessage(String privateKeyArmored, String encryptedMessage, String passphrase) throws Exception {
        InputStream keyIn = new ByteArrayInputStream(privateKeyArmored.getBytes());
        InputStream encryptedIn = new ArmoredInputStream(new ByteArrayInputStream(encryptedMessage.getBytes()));

        PGPObjectFactory pgpFactory = new PGPObjectFactory(PGPUtil.getDecoderStream(encryptedIn), new BcKeyFingerprintCalculator());
        Object obj = pgpFactory.nextObject();

        if (!(obj instanceof PGPEncryptedDataList)) {
            obj = pgpFactory.nextObject(); 
        }

        PGPEncryptedDataList encList = (PGPEncryptedDataList) obj;

        
        PGPSecretKeyRingCollection pgpSec = new PGPSecretKeyRingCollection(PGPUtil.getDecoderStream(keyIn), new BcKeyFingerprintCalculator());

        PGPPrivateKey privateKey = null;
        PGPPublicKeyEncryptedData encData = null;

        Iterator<?> it = encList.getEncryptedDataObjects();
        while (it.hasNext()) {
            Object item = it.next();
            PGPPublicKeyEncryptedData pked = (PGPPublicKeyEncryptedData) item;
            PGPSecretKey sk = pgpSec.getSecretKey(pked.getKeyID());
            if (sk != null) {
                privateKey = sk.extractPrivateKey(
                        new BcPBESecretKeyDecryptorBuilder(new BcPGPDigestCalculatorProvider())
                                .build(passphrase.toCharArray()));
                encData = pked;
                break;
            }
        }

        if (privateKey == null || encData == null) {
            throw new IllegalArgumentException("Matching secret key not found for decryption");
        }

        
        InputStream clear = encData.getDataStream(new BcPublicKeyDataDecryptorFactory(privateKey));
        PGPObjectFactory plainFactory = new PGPObjectFactory(clear, new BcKeyFingerprintCalculator());
        Object message = plainFactory.nextObject();

        if (message instanceof PGPLiteralData) {
            PGPLiteralData literalData = (PGPLiteralData) message;
            InputStream literalStream = literalData.getInputStream();
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            int ch;
            while ((ch = literalStream.read()) >= 0) {
                baos.write(ch);
            }
            return baos.toString("UTF-8");

        } else if (message instanceof PGPOnePassSignatureList) {
            throw new PGPException("Encrypted message contains a signed message - not literal data.");
        } else {
            throw new PGPException("Unknown message type.");
        }
    }

    private static PGPPublicKey readPublicKey(InputStream in) throws IOException, PGPException {
        try {
            in = PGPUtil.getDecoderStream(in);
            PGPPublicKeyRingCollection pgpPub = new PGPPublicKeyRingCollection(in, new BcKeyFingerprintCalculator());
            
            PGPPublicKey key = null;
            Iterator<PGPPublicKeyRing> rIt = pgpPub.getKeyRings();
            
            while (key == null && rIt.hasNext()) {
                PGPPublicKeyRing kRing = rIt.next();
                Iterator<PGPPublicKey> kIt = kRing.getPublicKeys();
                
                while (key == null && kIt.hasNext()) {
                    PGPPublicKey k = kIt.next();
                    Log.d("PGPUtils", "Found key ID: " + Long.toHexString(k.getKeyID()) + 
                                       ", isEncryptionKey: " + k.isEncryptionKey() + 
                                       ", algorithm: " + k.getAlgorithm());
                    
                    if (k.isEncryptionKey()) {
                        key = k;
                    }
                }
            }
            
            if (key == null) {
                throw new PGPException("No valid encryption key found in the provided key data");
            }
            
            Log.d("PGPUtils", "Using encryption key: " + Long.toHexString(key.getKeyID()));
            return key;
            
        } catch (PGPException e) {
            Log.e("PGPUtils", "Error reading public key: " + e.getMessage());
            throw new PGPException("Invalid public key format: " + e.getMessage(), e);
        } finally {
            try { in.close(); } catch (Exception e) {}
        }
    }
}
