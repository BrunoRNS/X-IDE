package org.xide.websocket.client;

import java.nio.file.Path;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import org.junit.jupiter.api.Test;

class PinnedTrustManagerTest {

	@Test
	void rejectsMalformedFingerprints() {
		assertThatThrownBy(() -> new PinnedTrustManager("not-a-fingerprint", null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void rejectsMissingCertificatesWithoutAFingerprint() {
		Path missing = Path.of("build", "does-not-exist.crt");
		assertThatThrownBy(() -> new PinnedTrustManager(null, missing)).isInstanceOf(CertificateException.class);
	}

	@Test
	void rejectsEmptyServerChains() throws Exception {
		String fingerprint = "00".repeat(32);
		PinnedTrustManager manager = new PinnedTrustManager(fingerprint, null);
		assertThatThrownBy(() -> manager.checkServerTrusted(null, "RSA")).isInstanceOf(CertificateException.class);
		assertThatThrownBy(() -> manager.checkServerTrusted(new X509Certificate[0], "RSA"))
			.isInstanceOf(CertificateException.class);
		assertArrayEquals(new X509Certificate[0], manager.getAcceptedIssuers());
	}

}
