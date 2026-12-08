package org.xide.ia;

import java.util.List;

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

/**
 * Validates submitted source code against the configured requirements.
 *
 * @author LuisOtavio13
 * @version 1.1.0
 */
public class CodeValidatorService {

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
		String systemPrompt = CodeValidationPromptBuilder.systemPrompt();
		String userPrompt = CodeValidationPromptBuilder.userPrompt(code, language, restriction, examples, bigo);

		ChatRequest request = ChatRequest.builder()
			.messages(SystemMessage.from(systemPrompt), UserMessage.from(userPrompt))
			.build();

		ChatResponse response = model.chat(request);
		CodeValidationResponse parsed = mapper.readValue(response.aiMessage().text(), CodeValidationResponse.class);
		return parsed.result();
	}

	/**
	 * Exposed for tests and callers that need the same language-scoping rule as the
	 * validator.
	 */
	static String restrictionForLanguage(String restriction, String language) {
		return CodeValidationPromptBuilder.restrictionForLanguage(restriction, language);
	}

}
