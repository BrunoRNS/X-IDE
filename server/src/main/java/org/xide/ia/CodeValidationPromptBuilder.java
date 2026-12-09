package org.xide.ia;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.xide.config.IaConfigEnv;
import org.xide.models.Example;
import org.xide.utils.SoutUtil;

/**
 * Builds and sanitizes prompt text for code validation requests.[
 *
 * @author LuisOtavio13
 * @version 1.1.0
 */
public final class CodeValidationPromptBuilder {

	private static final Pattern LANGUAGE_SCOPED_RESTRICTION = Pattern.compile(
			"^\\s*(?:for|in)\\s+(JavaScript|C\\+\\+|Python|Kotlin|Java|C|Rust|Go|Groovy)(?=\\s|[,.:]|$)",
			Pattern.CASE_INSENSITIVE);

	private CodeValidationPromptBuilder() {
	}

	public static String systemPrompt() {
		return SoutUtil.loadFromResources("ia/promat/base.txt")
			.formatted(IaConfigEnv.getTAG_CODE(), IaConfigEnv.getTAG_RESTRICTION(), IaConfigEnv.getTAG_RESTRICTION(),
					IaConfigEnv.getTAG_EXAMPLE());
	}

	public static String userPrompt(String code, String language, String restriction, List<Example> examples,
			String bigo) {
		String safeCode = sanitizeCode(code);
		String examplesString = generateStringByExamples(examples);
		String safeLanguage = (language == null || language.isBlank()) ? "unknown" : language;
		String safeRestriction = restrictionForLanguage(restriction, safeLanguage);
		String safeBigO = (bigo == null || bigo.isBlank()) ? "not specified" : bigo;

		return SoutUtil.loadFromResources("ia/promat/user.txt")
			.formatted(safeLanguage, examplesString, IaConfigEnv.getTAG_RESTRICTION(), safeRestriction,
					IaConfigEnv.getTAG_RESTRICTION(), IaConfigEnv.getTAG_RESTRICTION(), safeBigO,
					IaConfigEnv.getTAG_RESTRICTION(), IaConfigEnv.getTAG_CODE(), safeCode, IaConfigEnv.getTAG_CODE());
	}

	public static String restrictionForLanguage(String restriction, String language) {
		if (restriction == null || restriction.isBlank()) {
			return "none";
		}
		if (language == null || language.isBlank()) {
			return restriction;
		}

		Matcher scope = LANGUAGE_SCOPED_RESTRICTION.matcher(restriction);
		if (!scope.find()) {
			return restriction;
		}

		String scopedLanguage = scope.group(1).toLowerCase(Locale.ROOT).replace("c++", "cpp");
		String targetLanguage = language.toLowerCase(Locale.ROOT).replace("c++", "cpp");
		if (scopedLanguage.equals(targetLanguage)) {
			return restriction;
		}
		return "The original teacher restriction is scoped only to " + scopedLanguage + ". The target language is "
				+ targetLanguage + ", so the restriction does not apply to this submission.";
	}

	public static String sanitizeCode(String code) {
		if (code == null) {
			return "";
		}
		return code.replaceAll("(?i)</?" + IaConfigEnv.getTAG_CODE() + "\\s*>", "[BLOCKED_TAG]")
			.replaceAll("(?i)</?" + IaConfigEnv.getTAG_EXAMPLE() + "\\s*>", "[BLOCKED_TAG]")
			.replaceAll("(?i)</?" + IaConfigEnv.getTAG_RESTRICTION() + "\\s*>", "[BLOCKED_TAG]");
	}

	private static String generateStringByExamples(List<Example> examples) {
		if (examples == null || examples.isEmpty()) {
			return "none";
		}
		StringBuilder sb = new StringBuilder();
		for (Example example : examples) {
			sb.append("<").append(IaConfigEnv.getTAG_EXAMPLE()).append(">\n");
			sb.append("<")
				.append(IaConfigEnv.getTAG_LANG())
				.append(">")
				.append(example.getLang())
				.append("</")
				.append(IaConfigEnv.getTAG_LANG())
				.append(">\n");
			sb.append(example.getCode()).append("\n");
			sb.append("</").append(IaConfigEnv.getTAG_EXAMPLE()).append(">\n");
		}
		return sb.toString();
	}

}
