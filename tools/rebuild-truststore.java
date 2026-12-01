import java.io.*;
import java.security.*;
import java.security.cert.*;

/** Rebuild hatch-cacerts.jks = JDK cacerts + the CURRENT Hatch Egress CA.
 *  The proxy CA rotates; the v1.0 truststore holds a stale CA cert with
 *  the same DN but a different key, which fails PKIX with
 *  "Signature does not match". The current CA lives in the system bundle
 *  (/etc/ssl/certs/hatch-egress-ca.pem) — curl validates against it. */
public class RebuildTruststore {
    public static void main(String[] a) throws Exception {
        String jdkCacerts = a[0];   // $JAVA_HOME/lib/security/cacerts
        String hatchPem = a[1];     // /etc/ssl/certs/hatch-egress-ca.pem
        String out = a[2];          // target jks path
        char[] pw = "changeit".toCharArray();

        KeyStore ks = KeyStore.getInstance("JKS");
        try (FileInputStream in = new FileInputStream(jdkCacerts)) { ks.load(in, pw); }
        System.out.println("loaded JDK cacerts: " + ks.size() + " entries");

        CertificateFactory cf = CertificateFactory.getInstance("X.509");
        java.security.cert.Certificate hatch;
        try (FileInputStream in = new FileInputStream(hatchPem)) { hatch = cf.generateCertificate(in); }
        System.out.println("hatch CA: " + ((X509Certificate) hatch).getSubjectX500Principal());
        System.out.println("  serial=" + ((X509Certificate) hatch).getSerialNumber().toString(16));
        System.out.println("  notAfter=" + ((X509Certificate) hatch).getNotAfter());
        ks.setCertificateEntry("hatch-egress-ca", hatch);

        try (FileOutputStream o = new FileOutputStream(out)) { ks.store(o, pw); }
        System.out.println("wrote " + out + " (" + ks.size() + " entries)");
    }
}
