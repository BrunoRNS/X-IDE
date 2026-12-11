package org.xide.http.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.javalin.http.UploadedFile;
import org.xide.http.dto.ProblemDtos.CreateOrUpdateProblem;
import org.xide.http.dto.ProblemDtos.ExampleCode;
import org.xide.http.dto.ProblemDtos.ExampleIO;
import org.xide.http.dto.ProblemDtos.Limits;
import org.xide.models.Problem;
import org.xide.models.enums.BalloonColor;
import org.xide.models.enums.BigO;
import org.xide.models.enums.Lang;

/**
 * Imports a problem definition from the comment and PDF stored in an X-IDE ZIP archive.
 */
public final class XideProblemImporter {

	private static final int MAX_ARCHIVE_BYTES = 100 * 1024 * 1024;

	private static final int MAX_PDF_BYTES = 50 * 1024 * 1024;

	private static final ObjectMapper JSON = new ObjectMapper();

	private XideProblemImporter() {
	}

	public static Problem importProblem(UploadedFile uploadedArchive, BalloonColor balloon) throws Exception {
		if (uploadedArchive == null || uploadedArchive.filename() == null
				|| !uploadedArchive.filename().toLowerCase(Locale.ROOT).endsWith(".xide")) {
			throw new IllegalArgumentException("Choose a .xide archive.");
		}

		Path archive = Files.createTempFile("xide-import-", ".zip");
		ArchiveProblem imported;
		try {
			copyArchive(uploadedArchive.content(), archive);
			imported = readArchive(archive);
		}
		finally {
			Files.deleteIfExists(archive);
		}
		CreateOrUpdateProblem data = new CreateOrUpdateProblem(imported.data().title(), balloon, imported.data().bigO(),
				imported.data().recommentation(), imported.data().exampleCodes(), imported.data().examples(),
				imported.data().limits());
		return ProblemManagementService.create(data, imported.pdfContent(), imported.pdfName());
	}

	static ArchiveProblem readArchive(Path archive) throws IOException {
		String comment = readArchiveComment(archive);
		JsonNode root;
		try {
			root = JSON.readTree(comment);
		}
		catch (JsonProcessingException e) {
			throw new IllegalArgumentException("The .xide archive comment is not valid JSON.", e);
		}

		if (root == null || !"xide-exercise-archive".equals(root.path("format").asText())) {
			throw new IllegalArgumentException("The .xide archive has an unsupported format.");
		}

		JsonNode problem = root.path("problem");
		String title = requiredText(problem, "title").trim();
		if (title.length() < 5 || title.length() > 100) {
			throw new IllegalArgumentException("The problem title must have between 5 and 100 characters.");
		}
		BigO bigO = BigO.fromDatabase(requiredText(problem, "bigo"));
		String recommendation = optionalText(problem, "recommentation");
		String pdfName = pdfName(requiredText(problem, "pdf").trim());
		List<ExampleCode> codeExamples = parseCodeExamples(problem.path("exampleCodes"));
		List<Limits> limits = parseLimits(problem.path("limits"));
		List<ExampleIO> cases = parseSubtaskCases(root.path("project").path("subtasks"));

		try (ZipFile zip = new ZipFile(archive.toFile(), StandardCharsets.UTF_8)) {
			byte[] pdf = readPdf(zip, pdfName);
			CreateOrUpdateProblem data = new CreateOrUpdateProblem(title, BalloonColor.RED, bigO, recommendation,
					codeExamples, cases, limits);
			return new ArchiveProblem(data, pdf, pdfName);
		}
		catch (ZipException e) {
			throw new IllegalArgumentException("The uploaded file is not a valid .xide ZIP archive.", e);
		}
	}

	private static List<ExampleCode> parseCodeExamples(JsonNode codes) {
		if (codes.isMissingNode() || codes.isNull()) {
			return List.of();
		}
		if (!codes.isArray()) {
			throw new IllegalArgumentException("Problem exampleCodes must be an array.");
		}
		List<ExampleCode> result = new ArrayList<>();
		for (JsonNode code : codes) {
			result.add(new ExampleCode(Lang.fromDatabase(requiredText(code, "lang")), requiredText(code, "code")));
		}
		return result;
	}

	private static List<Limits> parseLimits(JsonNode values) {
		if (values.isMissingNode() || values.isNull()) {
			return List.of();
		}
		if (!values.isArray()) {
			throw new IllegalArgumentException("Problem limits must be an array.");
		}
		Map<Lang, Double> uniqueLimits = new EnumMap<>(Lang.class);
		for (JsonNode limit : values) {
			Lang language = Lang.fromDatabase(requiredText(limit, "lang"));
			JsonNode time = limit.get("timeMs");
			if (time == null || !time.isNumber()) {
				throw new IllegalArgumentException("Each language limit must include a numeric timeMs.");
			}
			double milliseconds = time.asDouble();
			if (milliseconds < 1000 || milliseconds > 60000 || milliseconds % 100 != 0) {
				throw new IllegalArgumentException(
						"Language limits must be multiples of 100 between 1000 and 60000 ms.");
			}
			if (uniqueLimits.putIfAbsent(language, milliseconds) != null) {
				throw new IllegalArgumentException("The .xide metadata contains duplicate language limits.");
			}
		}
		return uniqueLimits.entrySet().stream().map(entry -> new Limits(entry.getKey(), entry.getValue())).toList();
	}

	private static List<ExampleIO> parseSubtaskCases(JsonNode subtasks) {
		if (subtasks.isMissingNode() || subtasks.isNull()) {
			return List.of();
		}
		if (!subtasks.isArray()) {
			throw new IllegalArgumentException("Project subtasks must be an array.");
		}
		List<ExampleIO> cases = new ArrayList<>();
		for (JsonNode subtask : subtasks) {
			JsonNode subtaskCases = subtask.path("cases");
			if (subtaskCases.isMissingNode() || subtaskCases.isNull()) {
				continue;
			}
			if (!subtaskCases.isArray()) {
				throw new IllegalArgumentException("Subtask cases must be an array.");
			}
			for (JsonNode testCase : subtaskCases) {
				cases.add(new ExampleIO(requiredText(testCase, "input"), requiredText(testCase, "expectedOutput")));
			}
		}
		return cases;
	}

	private static byte[] readPdf(ZipFile zip, String filename) throws IOException {
		ZipEntry match = null;
		var entries = zip.entries();
		while (entries.hasMoreElements()) {
			ZipEntry entry = entries.nextElement();
			String entryName = entry.getName().replace('\\', '/');
			int slash = entryName.lastIndexOf('/');
			if (!entry.isDirectory() && entryName.substring(slash + 1).equals(filename)) {
				if (match != null) {
					throw new IllegalArgumentException("The .xide archive contains more than one matching PDF.");
				}
				match = entry;
			}
		}
		if (match == null) {
			throw new IllegalArgumentException("The PDF named in the .xide metadata was not found.");
		}
		try (InputStream input = zip.getInputStream(match);
				ByteArrayOutputStream output = new ByteArrayOutputStream()) {
			byte[] buffer = new byte[8192];
			int count;
			while ((count = input.read(buffer)) != -1) {
				if (output.size() + count > MAX_PDF_BYTES) {
					throw new IllegalArgumentException("The PDF in the .xide archive is too large.");
				}
				output.write(buffer, 0, count);
			}
			byte[] pdf = output.toByteArray();
			if (pdf.length < 5 || !new String(pdf, 0, 5, StandardCharsets.US_ASCII).equals("%PDF-")) {
				throw new IllegalArgumentException("The PDF in the .xide archive is invalid.");
			}
			return pdf;
		}
	}

	private static void copyArchive(InputStream input, Path archive) throws IOException {
		try (input; var output = Files.newOutputStream(archive)) {
			byte[] buffer = new byte[8192];
			int count;
			int total = 0;
			while ((count = input.read(buffer)) != -1) {
				if (total + count > MAX_ARCHIVE_BYTES) {
					throw new IllegalArgumentException("The .xide archive must not exceed 100 MB.");
				}
				output.write(buffer, 0, count);
				total += count;
			}
		}
	}

	private static String readArchiveComment(Path archive) throws IOException {
		try (RandomAccessFile file = new RandomAccessFile(archive.toFile(), "r")) {
			int tailLength = (int) Math.min(file.length(), 65557);
			if (tailLength < 22) {
				throw new IllegalArgumentException("The uploaded file is not a valid .xide ZIP archive.");
			}
			byte[] tail = new byte[tailLength];
			file.seek(file.length() - tailLength);
			file.readFully(tail);
			for (int index = tail.length - 22; index >= 0; index--) {
				if (littleEndianInt(tail, index) != 0x06054b50) {
					continue;
				}
				int commentLength = littleEndianShort(tail, index + 20);
				if (index + 22 + commentLength == tail.length) {
					if (commentLength == 0) {
						throw new IllegalArgumentException("The .xide archive has no JSON metadata comment.");
					}
					return new String(tail, index + 22, commentLength, StandardCharsets.UTF_8);
				}
			}
		}
		throw new IllegalArgumentException("The uploaded file is not a valid .xide ZIP archive.");
	}

	private static int littleEndianInt(byte[] bytes, int offset) {
		return (bytes[offset] & 0xff) | ((bytes[offset + 1] & 0xff) << 8) | ((bytes[offset + 2] & 0xff) << 16)
				| ((bytes[offset + 3] & 0xff) << 24);
	}

	private static int littleEndianShort(byte[] bytes, int offset) {
		return (bytes[offset] & 0xff) | ((bytes[offset + 1] & 0xff) << 8);
	}

	private static String pdfName(String value) {
		String normalized = value.replace('\\', '/');
		int slash = normalized.lastIndexOf('/');
		String name = slash < 0 ? normalized : normalized.substring(slash + 1);
		if (name.isBlank() || !name.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
			throw new IllegalArgumentException("The problem pdf field must name a PDF file.");
		}
		return name;
	}

	private static String requiredText(JsonNode object, String field) {
		JsonNode value = object.get(field);
		if (value == null || !value.isTextual() || value.asText().isBlank()) {
			throw new IllegalArgumentException("The .xide metadata must include " + field + ".");
		}
		return value.asText();
	}

	private static String optionalText(JsonNode object, String field) {
		JsonNode value = object.get(field);
		return value != null && value.isTextual() ? value.asText().trim() : "";
	}

	record ArchiveProblem(CreateOrUpdateProblem data, byte[] pdfContent, String pdfName) {
	}

}
