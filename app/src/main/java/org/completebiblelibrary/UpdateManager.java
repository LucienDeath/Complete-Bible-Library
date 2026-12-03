package org.completebiblelibrary;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.util.Base64;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.util.Locale;

/** Manual, opt-in updater. APK installation is always confirmed by Android. */
final class UpdateManager {
    private final Context context;
    UpdateManager(Context c) { context = c.getApplicationContext(); }

    JSONObject check(String manifestUrl, String publicKeyB64) throws Exception {
        requireHttps(manifestUrl);
        JSONObject m = readJson(manifestUrl);
        int code = m.getInt("versionCode");
        String name = m.getString("versionName");
        String apkUrl = m.getString("apkUrl");
        String sha = m.getString("sha256").toLowerCase(Locale.ROOT);
        String notes = m.optString("releaseNotes", "");
        String signature = m.getString("signature");
        requireHttps(apkUrl);
        if (!sha.matches("[0-9a-f]{64}")) throw new SecurityException("The update manifest has an invalid SHA-256 value.");
        if (publicKeyB64 == null || publicKeyB64.trim().isEmpty()) throw new SecurityException("Add the trusted update signing public key in Update Settings first.");
        String canonical = code + "\n" + name + "\n" + apkUrl + "\n" + sha + "\n" + notes;
        byte[] keyBytes = Base64.decode(publicKeyB64.trim(), Base64.DEFAULT);
        PublicKey key = KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(keyBytes));
        Signature verifier = Signature.getInstance("Ed25519");
        verifier.initVerify(key); verifier.update(canonical.getBytes("UTF-8"));
        if (!verifier.verify(Base64.decode(signature, Base64.DEFAULT))) throw new SecurityException("Update signature verification failed. Nothing was installed.");
        int current = context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionCode;
        JSONObject out = new JSONObject();
        out.put("versionCode", code).put("versionName", name).put("releaseNotes", notes)
           .put("updateAvailable", code > current).put("currentVersionCode", current)
           .put("apkUrl", apkUrl).put("sha256", sha).put("verified", true);
        return out;
    }

    JSONObject downloadAndPrompt(String manifestUrl, String publicKeyB64) throws Exception {
        JSONObject info = check(manifestUrl, publicKeyB64);
        if (!info.getBoolean("updateAvailable")) return info.put("message", "The app is already up to date.");
        File apk = new File(context.getCacheDir(), "verified-app-update.apk");
        URL url = new URL(info.getString("apkUrl"));
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(60000); c.setInstanceFollowRedirects(false);
        try {
            if (c.getResponseCode() != 200) throw new IOException("Update download failed (HTTP " + c.getResponseCode() + ").");
            try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(apk)) {
                byte[] b = new byte[65536]; int n; while ((n = in.read(b)) != -1) out.write(b, 0, n); out.getFD().sync();
            }
        } finally { c.disconnect(); }
        String actual = sha256(apk);
        if (!actual.equals(info.getString("sha256"))) { apk.delete(); throw new SecurityException("Downloaded APK hash did not match the signed manifest. File deleted."); }
        android.content.pm.PackageInfo candidate=context.getPackageManager().getPackageArchiveInfo(apk.getAbsolutePath(),0);
        if(candidate==null || !context.getPackageName().equals(candidate.packageName)) { apk.delete(); throw new SecurityException("The signed update is not an update for this app. File deleted."); }
        PackageManager pm = context.getPackageManager();
        PackageInstaller installer = pm.getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        int sessionId = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(sessionId); InputStream in = new FileInputStream(apk); OutputStream out = session.openWrite("base.apk", 0, apk.length())) {
            byte[] b = new byte[65536]; int n; while ((n = in.read(b)) != -1) out.write(b, 0, n); session.fsync(out);
            Intent callback = new Intent(context, MainActivity.class).setAction("org.completebiblelibrary.UPDATE_STATUS");
            PendingIntent pending = PendingIntent.getActivity(context, sessionId, callback, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
            session.commit(pending.getIntentSender());
        } catch (Exception e) { installer.abandonSession(sessionId); throw e; }
        info.put("message", "Update verified. Android will ask you to confirm installation.");
        return info;
    }

    private JSONObject readJson(String u) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(20000); c.setInstanceFollowRedirects(false);
        try { if (c.getResponseCode()!=200) throw new IOException("Update check failed (HTTP " + c.getResponseCode() + ").");
            ByteArrayOutputStream b=new ByteArrayOutputStream(); try(InputStream in=c.getInputStream()){byte[] x=new byte[8192];int n;while((n=in.read(x))!=-1)b.write(x,0,n);} return new JSONObject(b.toString("UTF-8"));
        } finally { c.disconnect(); }
    }
    private static void requireHttps(String s) throws Exception { URI u=new URI(s); if(!"https".equalsIgnoreCase(u.getScheme()) || u.getHost()==null) throw new SecurityException("Updates must use a valid HTTPS address."); }
    private static String sha256(File f) throws Exception { MessageDigest d=MessageDigest.getInstance("SHA-256"); try(InputStream in=new FileInputStream(f)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)d.update(b,0,n);} StringBuilder s=new StringBuilder();for(byte x:d.digest())s.append(String.format(Locale.ROOT,"%02x",x));return s.toString(); }
}
