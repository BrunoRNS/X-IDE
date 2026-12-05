package org.xide.problem.ui;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

import org.icepdf.core.pobjects.Document;
import org.junit.jupiter.api.Test;

/**
 * Confirms that the manual Ogro statement opens in the client's embedded IcePDF reader.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
class OgroPdfCompatibilityTest {

	@Test
	void opensTheOgroStatementWithIcePdf() throws Exception {
		byte[] pdf = Files.readAllBytes(Path.of("../infra/ogro/ogro.pdf"));
		Document document = new Document();
		try {
			document.setByteArray(pdf, 0, pdf.length, "Ogro");

			assertThat(document.getNumberOfPages()).isPositive();
			assertThat(document.getPageText(0)).isNotNull();
		}
		finally {
			document.dispose();
		}
	}

}
