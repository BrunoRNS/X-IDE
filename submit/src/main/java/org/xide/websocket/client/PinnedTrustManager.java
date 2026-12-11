package org.xide.websocket.client;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.HexFormat;
import java.util.Locale;

import javax.net.ssl.X509TrustManager;

/**
 * Trust manager that accepts exactly the main server certificate pinned by SHA-256
 * fingerprint.
 *
 * <p>
 * The worker is a machine client, so there is no interactive trust-on-first-use prompt.
 * The fingerprint comes from {@code SUBMIT_TLS_FINGERPRINT} or, when absent, from the
 * shared {@code server.crt} volume. Any other certificate is rejected, including a
 * regenerated certificate with the same host name.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class PinnedTrustManager implements X509TrustManager {

	private final String expectedFingerprint;

	/**
	 * Creates a trust manager.
	 * @param fingerprint configured SHA-256 fingerprint, or {@code null}
	 * @param certificateFile certificate used to derive the fingerprint when none is
	 * configured
	 * @throws GeneralSecurityException when neither source provides a valid fingerprint
	 */
	public PinnedTrustManager(String fingerprint, Path certificateFile) throws GeneralSecurityException {
		if (fingerprint != null && !fingerprint.isBlank()) {
			this.expectedFingerprint = normalize(fingerprint);
			return;
		}
		if (certificateFile == null || !Files.isRegularFile(certificateFile)) {
			throw new CertificateException(
					"Set SUBMIT_TLS_FINGERPRINT or provide the server certificate at " + certificateFile);
		}
		this.expectedFingerprint = fingerprintOf(certificateFile);
	}

	@Override
	public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
		throw new CertificateException("The submit worker does not accept client certificates");
	}

	@Override
	public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
		if (chain == null || chain.length == 0) {
			throw new CertificateException("The server did not provide a certificate");
		}
		X509Certificate certificate = chain[0];
		certificate.checkValidity();
		String actual = fingerprint(certificate);
		if (!expectedFingerprint.equals(actual)) {
			throw new CertificateException("The server certificate does not match the pinned fingerprint. Expected "
					+ display(expectedFingerprint) + " but received " + display(actual));
		}
	}

	@Override
	public X509Certificate[] getAcceptedIssuers() {
		return new X509Certificate[0];
	}

	private static String fingerprintOf(Path certificateFile) throws CertificateException {
		try (InputStream input = Files.newInputStream(certificateFile)) {
			CertificateFactory factory = CertificateFactory.getInstance("X.509");
			X509Certificate certificate = (X509Certificate) factory.generateCertificate(input);
			return fingerprint(certificate);
		}
		catch (IOException | GeneralSecurityException error) {
			throw new CertificateException("Unable to read the server certificate " + certificateFile, error);
		}
	}

	private static String fingerprint(X509Certificate certificate) throws CertificateException {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded());
			return HexFormat.of().withUpperCase().formatHex(digest);
		}
		catch (GeneralSecurityException error) {
			throw new CertificateException("Unable to calculate the server certificate fingerprint", error);
		}
	}

	private static String normalize(String value) {
		String normalized = value.replace(":", "").replaceAll("\\s", "").toUpperCase(Locale.ROOT);
		if (!normalized.matches("[0-9A-F]{64}")) {
			throw new IllegalArgumentException("Expected a 32-byte SHA-256 fingerprint");
		}
		return normalized;
	}

	private static String display(String fingerprint) {
		return HexFormat.ofDelimiter(":").withUpperCase().formatHex(HexFormat.of().parseHex(fingerprint));
	}

}
