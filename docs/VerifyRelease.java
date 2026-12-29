import com.android.apksig.ApkVerifier;
import java.io.File;
import java.security.MessageDigest;

/** Run with the Android SDK apksigner jar on the classpath. */
class VerifyRelease {
    public static void main(String[] args) throws Exception {
        var result = new ApkVerifier.Builder(new File(args[0])).build().verify();
        if (!result.isVerified() || result.getSignerCertificates().size() != 1) {
            throw new SecurityException("Expected one verified APK signer. " + result.getErrors());
        }
        byte[] cert = result.getSignerCertificates().get(0).getEncoded();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(cert)) {
            System.out.printf("%02x", b);
        }
        System.out.println();
    }
}
