package org.xide.ia;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.ollama.OllamaChatModel;
import org.xide.config.IaConfigEnv;
import org.xide.models.Example;
import org.xide.utils.SoutUtil;

/**
 * Validates submitted source code against the configured requirements.
 *
 * @author LuisOtavio13
 * @version 1.1.0
 */
public class CodeValidatorService {

	private static final Pattern LANGUAGE_SCOPED_RESTRICTION = Pattern.compile(
			"^\\s*(?:for|in)\\s+(JavaScript|C\\+\\+|Python|Kotlin|Java|C|Rust|Go|Groovy)(?=\\s|[,.:]|$)",
			Pattern.CASE_INSENSITIVE);

	private final ChatModel model;

	private final ObjectMapper mapper;

	public CodeValidatorService() {
		this.model = OllamaChatModel.builder()
			.baseUrl(IaConfigEnv.getIaHost())
			.modelName(IaConfigEnv.getIA_MODEL())
			.responseFormat(Schema.getResponseFormat())
			.temperature(0.0)
			.build();
		this.mapper = new ObjectMapper();
	}

	public boolean validateCode(String code, String language, String restriction, List<Example> examples, String bigo)
			throws JsonProcessingException {
		String safeCode = sanitizeCode(code);
		String examplesString = generateStringByExamples(examples);
		String safeLanguage = (language == null || language.isBlank()) ? "unknown" : language;
		String safeRestriction = restrictionForLanguage(restriction, safeLanguage);
		String safeBigO = (bigo == null || bigo.isBlank()) ? "not specified" : bigo;

		String systemPrompt = SoutUtil.loadFromResources("ia/promat/base.txt")
			.formatted(IaConfigEnv.getTegCode(), IaConfigEnv.getTegRestriction(), IaConfigEnv.getTegRestriction(),
					IaConfigEnv.getTegExample());

		String userPrompt = """
				TARGET LANGUAGE:
				%s

				REFERENCE CODE EXAMPLES:
				%s

				TEACHER RESTRICTION:
				<%s>
				%s
				</%s>

				ALLOWED TIME COMPLEXITY:
				<%s>
				%s
				</%s>

				STUDENT SOURCE CODE:
				<%s>
				%s
				</%s>
				""".formatted(safeLanguage, examplesString, IaConfigEnv.getTegRestriction(), safeRestriction,
				IaConfigEnv.getTegRestriction(), IaConfigEnv.getTegRestriction(), safeBigO,
				IaConfigEnv.getTegRestriction(), IaConfigEnv.getTegCode(), safeCode, IaConfigEnv.getTegCode());

		ChatRequest request = ChatRequest.builder()
			.messages(SystemMessage.from(systemPrompt), UserMessage.from(userPrompt))
			.build();

		ChatResponse response = model.chat(request);
		CodeValidationResponse parsed = mapper.readValue(response.aiMessage().text(), CodeValidationResponse.class);
		return parsed.result();
	}

	static String restrictionForLanguage(String restriction, String language) {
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

	private String sanitizeCode(String code) {
		if (code == null)
			return "";
		return code.replaceAll("(?i)</?" + IaConfigEnv.getTegCode() + "\\s*>", "[BLOCKED_TAG]")
			.replaceAll("(?i)</?" + IaConfigEnv.getTegExample() + "\\s*>", "[BLOCKED_TAG]")
			.replaceAll("(?i)</?" + IaConfigEnv.getTegRestriction() + "\\s*>", "[BLOCKED_TAG]");
	}

	private String generateStringByExamples(List<Example> examples) {
		if (examples == null || examples.isEmpty())
			return "none";
		StringBuilder sb = new StringBuilder();
		for (Example example : examples) {
			sb.append("<").append(IaConfigEnv.getTegExample()).append(">\n");
			sb.append("<")
				.append(IaConfigEnv.getTegLang())
				.append(">")
				.append(example.getLang())
				.append("</")
				.append(IaConfigEnv.getTegLang())
				.append(">\n");
			sb.append(example.getCode()).append("\n");
			sb.append("</").append(IaConfigEnv.getTegExample()).append(">\n");
		}
		return sb.toString();
	}

}
