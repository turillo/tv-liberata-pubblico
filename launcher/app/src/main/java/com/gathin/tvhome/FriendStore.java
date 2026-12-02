package com.gathin.tvhome;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * 1.3.0: the friends' state (unlocked or not, and the WireGuard configuration with its private key), encrypted in
 * this app's private space with an AES-GCM key that lives in the Android Keystore and never leaves it. The file is
 * useless without that key; wipe() deletes both. Nothing here is ever logged.
 */
final class FriendStore {

    private static final String TAG = "TvHome.Friend";
    private static final String KEYSTORE = "AndroidKeyStore", ALIAS = "tvliberata_amico", FILE = "amico.bin";
    private static final int IV = 12, TAG_BITS = 128;

    private FriendStore() {
    }

    private static File file(Context c) {
        return new File(c.getApplicationContext().getFilesDir(), FILE);
    }

    private static SecretKey key(boolean create) throws Exception {
        KeyStore ks = KeyStore.getInstance(KEYSTORE);
        ks.load(null);
        if (ks.containsAlias(ALIAS)) return ((KeyStore.SecretKeyEntry) ks.getEntry(ALIAS, null)).getSecretKey();
        if (!create) return null;
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE);
        g.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return g.generateKey();
    }

    /** The stored text, or null (nothing stored, or it cannot be read: then it is wiped). */
    static synchronized String read(Context c) {
        File f = file(c);
        if (!f.isFile()) return null;
        try {
            byte[] all;
            try (InputStream in = new FileInputStream(f)) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0 && out.size() < 64_000) out.write(buf, 0, n);
                all = out.toByteArray();
            }
            SecretKey k = key(false);
            if (k == null || all.length <= IV) throw new IOException("no key");
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.DECRYPT_MODE, k, new GCMParameterSpec(TAG_BITS, Arrays.copyOf(all, IV)));
            return new String(ci.doFinal(all, IV, all.length - IV), StandardCharsets.UTF_8);
        } catch (Exception e) {
            Log.w(TAG, "friend state unreadable, wiped");
            wipe(c);
            return null;
        }
    }

    /** Encrypts and stores (atomically). False when the Keystore refuses. */
    static synchronized boolean write(Context c, String text) {
        try {
            SecretKey k = key(true);
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.ENCRYPT_MODE, k);
            byte[] iv = ci.getIV(), body = ci.doFinal(text.getBytes(StandardCharsets.UTF_8));
            File f = file(c), tmp = new File(f.getPath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(iv);
                out.write(body);
            }
            if (!tmp.renameTo(f)) throw new IOException("not renamed");
            return true;
        } catch (Exception e) {
            Log.w(TAG, "friend state not saved: " + e.getClass().getSimpleName());
            return false;
        }
    }

    /** Deletes the file and the key. */
    static synchronized void wipe(Context c) {
        File f = file(c);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
        //noinspection ResultOfMethodCallIgnored
        new File(f.getPath() + ".tmp").delete();
        try {
            KeyStore ks = KeyStore.getInstance(KEYSTORE);
            ks.load(null);
            if (ks.containsAlias(ALIAS)) ks.deleteEntry(ALIAS);
        } catch (Exception ignored) {
            // the file is gone anyway
        }
    }

    static boolean exists(Context c) {
        return file(c).isFile();
    }
}
