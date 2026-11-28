import com.android.apksig.ApkSigner;
import com.android.apksig.ApkVerifier;
import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.HexFormat;
import java.util.List;

public class SignMapApk {
    private static final String EXPECTED_CERT =
            "a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc";

    private static String fingerprint(X509Certificate certificate) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(certificate.getEncoded()));
    }

    public static void main(String[] args) throws Exception {
        PrivateKey key = KeyFactory.getInstance("RSA").generatePrivate(
                new PKCS8EncodedKeySpec(Files.readAllBytes(Path.of(args[0]))));
        X509Certificate certificate;
        try (InputStream stream = Files.newInputStream(Path.of(args[1]))) {
            certificate = (X509Certificate) CertificateFactory.getInstance("X.509")
                    .generateCertificate(stream);
        }
        String expectedCert = args.length == 5 ? args[4] : EXPECTED_CERT;
        if (!expectedCert.equals(fingerprint(certificate))) {
            throw new IllegalStateException("The signing certificate does not match the original");
        }
        ApkSigner.SignerConfig config = new ApkSigner.SignerConfig.Builder(
                "ANDROID", key, List.of(certificate)).build();
        File output = new File(args[3]);
        new ApkSigner.Builder(List.of(config))
                .setInputApk(new File(args[2]))
                .setOutputApk(output)
                .setMinSdkVersion(24)
                .setV1SigningEnabled(false)
                .setV2SigningEnabled(true)
                .setV3SigningEnabled(false)
                .build().sign();

        ApkVerifier.Result verification = new ApkVerifier.Builder(output)
                .setMinCheckedPlatformVersion(24)
                .setMaxCheckedPlatformVersion(29)
                .build().verify();
        if (!verification.isVerified() || !verification.isVerifiedUsingV2Scheme()
                || verification.getSignerCertificates().size() != 1
                || !expectedCert.equals(fingerprint(verification.getSignerCertificates().get(0)))) {
            throw new IllegalStateException("Signature verification failed: " + verification.getErrors());
        }
        System.out.println("Verified APK Signature Scheme v2; certificate SHA-256 " + expectedCert);
    }
}
