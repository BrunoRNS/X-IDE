package org.xide.http.service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.xide.models.enums.Lang;

class XideProblemImporterTest {

	@TempDir
	Path tempDir;

	@Test
	void readsMetadataFromArchiveCommentAndImportsPdfAndSubtaskCases() throws Exception {
		Path archive = tempDir.resolve("problem.xide");
		byte[] pdf = "%PDF-1.4 test".getBytes(StandardCharsets.US_ASCII);
		try (ZipOutputStream zip = new ZipOutputStream(java.nio.file.Files.newOutputStream(archive))) {
			zip.setComment("""
					{"format":"xide-exercise-archive","problem":{"title":"Festa Junina","bigo":"n1",
					"recommentation":"Use the three coordinates.","exampleCodes":[
					{"lang":"csharp","code":"example"}
					],"examples":[],"limits":[{"lang":"csharp","timeMs":30000}],"pdf":"statement.pdf"},
					"project":{"subtasks":[{"cases":[{"input":"1\\n","expectedOutput":"2\\n"}]}]}}
					""");
			zip.putNextEntry(new ZipEntry("documents/statement.pdf"));
			zip.write(pdf);
			zip.closeEntry();
		}

		XideProblemImporter.ArchiveProblem result = XideProblemImporter.readArchive(archive);

		assertThat(result.data().title()).isEqualTo("Festa Junina");
		assertThat(result.data().exampleCodes()).singleElement().satisfies(example -> {
			assertThat(example.lang()).isEqualTo(Lang.CSHARP);
			assertThat(example.code()).isEqualTo("example");
		});
		assertThat(result.data().limits()).singleElement().satisfies(limit -> {
			assertThat(limit.lang()).isEqualTo(Lang.CSHARP);
			assertThat(limit.timeMs()).isEqualTo(30000);
		});
		assertThat(result.data().examples()).singleElement().satisfies(example -> {
			assertThat(example.input()).isEqualTo("1\n");
			assertThat(example.output()).isEqualTo("2\n");
		});
		assertThat(result.pdfContent()).isEqualTo(pdf);
		assertThat(result.pdfName()).isEqualTo("statement.pdf");
	}

	@Test
	void rejectsArchivesWithoutMetadataComment() throws Exception {
		Path archive = tempDir.resolve("no-comment.xide");
		try (ZipOutputStream zip = new ZipOutputStream(java.nio.file.Files.newOutputStream(archive))) {
			zip.finish();
		}

		assertThatThrownBy(() -> XideProblemImporter.readArchive(archive)).isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("no JSON metadata comment");
	}

}
