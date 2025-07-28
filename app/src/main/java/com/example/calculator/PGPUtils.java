package com.example.calculator;

import org.bouncycastle.bcpg.ArmoredInputStream;
import org.bouncycastle.openpgp.*;
import org.bouncycastle.openpgp.operator.bc.*;
import org.bouncycastle.bcpg.ArmoredOutputStream;

import java.io.*;
import java.security.Security;
import java.util.Date;
import java.util.Iterator;

public class PGPUtils {

    static {
        Security.addProvider(new org.bouncycastle.jce.provider.BouncyCastleProvider());
    }

    public static String encryptMessage(String publicKeyArmored, String message) throws Exception {
        InputStream keyIn = new ByteArrayInputStream(publicKeyArmored.getBytes());
        PGPPublicKey pubKey = readPublicKey(keyIn);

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
            obj = pgpFactory.nextObject(); // in case it's a marker packet
        }

        PGPEncryptedDataList encList = (PGPEncryptedDataList) obj;

        // Load private key ring collection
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

        // Decrypt the message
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

    private static PGPPublicKey readPublicKey(InputStream in) throws Exception {
        PGPPublicKeyRingCollection pgpPub = new PGPPublicKeyRingCollection(PGPUtil.getDecoderStream(in), new BcKeyFingerprintCalculator());

        for (PGPPublicKeyRing keyRing : pgpPub) {
            for (PGPPublicKey key : keyRing) {
                if (key.isEncryptionKey()) return key;
            }
        }

        throw new IllegalArgumentException("No encryption key found in public key");
    }
}
