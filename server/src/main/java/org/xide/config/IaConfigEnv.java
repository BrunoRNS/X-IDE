package org.xide.config;

import org.xide.utils.EnvRead;

/**
 * Provides configuration values used by the AI integration.
 *
 * @author LuisOtavio13
 * @version 1.1.0
 */
public class IaConfigEnv {

	private static String IA_HOST = "https://appearance-employee-bouquet-talked.trycloudflare.com";

	private static String IA_MODEL = "llama3.1";

	private final static String TAG_CODE = "student_code";

	private final static String TAG_EXAMPLE = "example";

	private final static String TAG_LANG = "language";

	private final static String TAG_RESTRICTION = "restriction";

	static {
		String host = EnvRead.get("IA_HOST");
		String model = EnvRead.get("IA_MODEL");
		if (host != null && !host.isEmpty())
			IA_HOST = host;
		if (model != null && !model.isEmpty())
			IA_MODEL = model;
	}

	public static String getIaHost() {
		return IA_HOST;
	}

	public static String getIA_MODEL() {
		return IA_MODEL;
	}

	public static String getTAG_CODE() {
		return TAG_CODE;
	}

	public static String getTAG_EXAMPLE() {
		return TAG_EXAMPLE;
	}

	public static String getTAG_LANG() {
		return TAG_LANG;
	}

	public static String getTAG_RESTRICTION() {
		return TAG_RESTRICTION;
	}

}
