package org.xide.ia;

import dev.langchain4j.model.chat.request.ResponseFormat;
import dev.langchain4j.model.chat.request.ResponseFormatType;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import dev.langchain4j.model.chat.request.json.JsonSchema;

public class Schema {

	public static ResponseFormat getResponseFormat() {
		ResponseFormat responseFormat = ResponseFormat.builder()
			.type(ResponseFormatType.JSON)
			.jsonSchema(getJsonSchema())
			.build();

		return responseFormat;
	}

	private static JsonSchema getJsonSchema() {
		JsonSchema jsonSchema = JsonSchema.builder().name("validateCode").rootElement(getJsonObjectSchema()).build();

		return jsonSchema;
	}

	private static JsonObjectSchema getJsonObjectSchema() {
		JsonObjectSchema jsonObjectSchema = JsonObjectSchema.builder()
			.addBooleanProperty("result",
					"true if the code is valid and violates NONE of the restrictions; false if ANY restriction is violated"

			)
			.required("result")
			.build();

		return jsonObjectSchema;
	}

}
