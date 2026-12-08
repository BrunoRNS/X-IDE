package org.xide.config;

import org.xide.utils.EnvRead;

public class IaConfigEnv {

	private static String IA_HOST = "https://appearance-employee-bouquet-talked.trycloudflare.com";

	private static String IA_MODEL = "llama3.1";

	private static String tegCode = "student_code";

	private static String tegExample = "example";

	private static String tegLang = "language";

	private static String tegRestriction = "restriction";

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

	public static String getTegCode() {
		return tegCode;
	}

	public static String getTegExample() {
		return tegExample;
	}

	public static String getTegLang() {
		return tegLang;
	}

	public static String getTegRestriction() {
		return tegRestriction;
	}

}
