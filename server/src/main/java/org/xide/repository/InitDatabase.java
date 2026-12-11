package org.xide.repository;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Objects;

import org.xide.models.Code;
import org.xide.models.Example;
import org.xide.models.Problem;
import org.xide.models.Soluction;
import org.xide.models.Submission;
import org.xide.models.User;
import org.xide.utils.EnvRead;

/**
 * Creates database tables from bundled SQL scripts if absent and migrates older schemas
 * (e.g. renames legacy {@code titile} column, adds {@code restriction}). SQL loaded via
 * {@link org.xide.utils.SqlUtil}.
 *
 * @since v1.0.0
 * @author LuisOtavio13
 */
public class InitDatabase {

	private static Connection databaseConection;

	public InitDatabase(Connection c) {
		InitDatabase.databaseConection = c;
	}

	public void init() throws Exception {
		try (Statement smt = databaseConection.createStatement()) {
			smt.execute(User.getTableCreate());
			smt.execute(Problem.getProblemTableCreate());
			addMissingProblemColumns(smt);
			smt.execute(Problem.getProblemTimesTableCreate());
			addCSharpLanguage(smt, "problem_times");
			smt.execute(Example.getTableCreate());
			addCSharpLanguage(smt, "example");
			smt.execute(Soluction.getTableCreate());
			smt.execute(Code.getTableCreate());
			smt.execute(Submission.getTableCreate());
			addSubmissionStates(smt);
			smt.execute(Submission.getTriggerInsert());
		}
		configureDevMode();
		System.out.println("Tables create!");
	}

	/**
	 * Keeps databases created with older schemas in sync: the title column was once
	 * created as `titile`, and `restriction` was added later.
	 */
	private void addMissingProblemColumns(Statement smt) throws Exception {
		if (!hasColumn(smt, "problem", "title")) {
			if (hasColumn(smt, "problem", "titile")) {
				smt.execute("ALTER TABLE problem CHANGE COLUMN titile title TEXT NOT NULL");
			}
			else {
				smt.execute("ALTER TABLE problem ADD COLUMN title TEXT NOT NULL");
			}
		}
		if (!hasColumn(smt, "problem", "restriction")) {
			smt.execute("ALTER TABLE problem ADD COLUMN restriction TEXT");
		}
	}

	/**
	 * Adds detailed verdicts to databases created before submission errors were
	 * distinguishable from wrong answers.
	 */
	private void addSubmissionStates(Statement smt) throws Exception {
		try (ResultSet columns = smt.executeQuery("SHOW COLUMNS FROM submissions LIKE 'state'")) {
			if (columns.next()) {
				String type = columns.getString("Type");
				if (type != null && type.contains("'compilation_error'") && type.contains("'runtime_error'")
						&& type.contains("'output_limit_exceeded'")) {
					return;
				}
			}
		}
		smt.execute("ALTER TABLE submissions MODIFY COLUMN state ENUM('wa', 'accepted', 'presentation_error', "
				+ "'time_limite_exceeded', 'memory_exceeded', 'compilation_error', 'runtime_error', "
				+ "'output_limit_exceeded') NOT NULL");
	}

	private void addCSharpLanguage(Statement smt, String table) throws Exception {
		try (ResultSet columns = smt.executeQuery("SHOW COLUMNS FROM " + table + " LIKE 'lang'")) {
			if (columns.next()) {
				String type = columns.getString("Type");
				if (type != null && type.contains("'csharp'")) {
					return;
				}
			}
		}
		smt.execute("ALTER TABLE " + table
				+ " MODIFY COLUMN lang ENUM('python', 'kotlin', 'java', 'cpp', 'c', 'rust', 'go', 'groovy', "
				+ "'javascript', 'csharp') NOT NULL");
	}

	public void configureDevMode() {
		if ("1".equals(Objects.requireNonNullElse(EnvRead.get("DEV_MODE"), "0").trim())) {
			seedDemoDataIfNeeded();
		}
	}

	private void seedDemoDataIfNeeded() {
		String flag = System.getenv("XIDE_SEED_DEMO_DATA");
		if (flag == null || !flag.equalsIgnoreCase("true")) {
			return;
		}
		try {
			if (UserRepo.getUser("tester@xide.local", "test") == null) {
				UserRepo.save("tester@xide.local", "test", "Demo Tester");
				System.out.println("Seeded demo user tester@xide.local / test");
			}
		}
		catch (Exception error) {
			System.out.println("Demo seed failed: " + error.getMessage());
		}
	}

	private boolean hasColumn(Statement smt, String table, String column) throws Exception {
		try (ResultSet columns = smt.executeQuery("SHOW COLUMNS FROM " + table + " LIKE '" + column + "'")) {
			return columns.next();
		}
	}

}
